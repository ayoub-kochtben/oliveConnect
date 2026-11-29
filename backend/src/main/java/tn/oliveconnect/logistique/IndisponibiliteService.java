package tn.oliveconnect.logistique;

import static org.springframework.data.mongodb.core.query.Criteria.where;

import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import tn.oliveconnect.common.exception.ErreurMetierException;
import tn.oliveconnect.notification.CategorieNotification;
import tn.oliveconnect.notification.NotificationService;
import tn.oliveconnect.notification.NouvelleNotification;
import tn.oliveconnect.ressource.Ressource;
import tn.oliveconnect.ressource.RessourceRepository;
import tn.oliveconnect.ressource.TypeRessource;
import tn.oliveconnect.tournee.StatutTournee;
import tn.oliveconnect.tournee.Tournee;
import tn.oliveconnect.utilisateur.Role;
import tn.oliveconnect.utilisateur.Utilisateur;

/**
 * Périodes d'indisponibilité des ressources (décision 8), gérées par le responsable logistique.
 *
 * Règles :
 * - la période commence aujourd'hui ou plus tard, et finit le même jour ou après ;
 * - deux périodes d'une même ressource ne se chevauchent pas ;
 * - une ressource indisponible n'est plus proposée à la planification ces jours-là ;
 * - si la ressource est déjà dans une tournée planifiée ou en cours pendant la période, la période est enregistrée
 *   et les tournées concernées sont renvoyées (« conflits ») pour que la logistique remplace la ressource ;
 *   les responsables de collecte sont prévenus.
 * Choix retenu : une indisponibilité ne change pas l'état de la ressource (l'état reste la situation durable).
 */
@Service
@RequiredArgsConstructor
public class IndisponibiliteService {

    static final DateTimeFormatter FORMAT_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /** Statuts des tournées dont les ressources peuvent encore être remplacées. */
    static final Set<StatutTournee> REMPLACABLES = Set.of(StatutTournee.PLANIFIEE, StatutTournee.EN_COURS);

    public record IndisponibiliteRequete(String ressourceId, LocalDate debut, LocalDate fin, MotifIndisponibilite motif,
            String detail) {
    }

    /** Une tournée qui utilise la ressource pendant la période. */
    public record TourneeConcernee(String id, String numero, LocalDate date, String nomChefEquipe, StatutTournee statut,
            String libelleStatut) {

        static TourneeConcernee depuis(Tournee tournee) {
            return new TourneeConcernee(tournee.getId(), tournee.getNumero(), tournee.getDate(), tournee.getNomChefEquipe(),
                    tournee.getStatut(), tournee.getStatut().getLibelle());
        }
    }

    public record IndisponibiliteReponse(String id, String ressourceId, String codeRessource, TypeRessource typeRessource,
            String libelleType, String nomRessource, LocalDate debut, LocalDate fin, MotifIndisponibilite motif,
            String libelleMotif, String detail, String nomAuteur, List<TourneeConcernee> tournees) {
    }

    /** Résultat du contrôle pendant la saisie : erreurs bloquantes et tournées concernées. */
    public record Verification(Map<String, String> erreurs, List<TourneeConcernee> tournees) {
    }

    private final IndisponibiliteRepository indisponibiliteRepository;
    private final RessourceRepository ressourceRepository;
    private final NotificationService notificationService;
    private final MongoTemplate mongoTemplate;
    private final Clock horloge;

    // --- Lecture ---

    /** Identifiants des ressources indisponibles ce jour-là (planification, calendrier, accueil). */
    public Set<String> indisponiblesLe(LocalDate jour) {
        return periodes(jour, jour).stream().map(Indisponibilite::getRessourceId).collect(Collectors.toSet());
    }

    /** Périodes non annulées qui touchent l'intervalle [du, au]. */
    public List<Indisponibilite> periodes(LocalDate du, LocalDate au) {
        return indisponibiliteRepository.findByAnnuleeFalseAndDebutLessThanEqualAndFinGreaterThanEqualOrderByDebutAsc(au, du);
    }

    /** Périodes en cours ou à venir, avec leurs tournées concernées. */
    public List<IndisponibiliteReponse> aVenir() {
        LocalDate aujourdhui = LocalDate.now(horloge);
        return mongoTemplate.find(Query.query(where("annulee").is(false).and("fin").gte(aujourdhui)).with(Sort.by("debut", "codeRessource")),
                Indisponibilite.class).stream().map(this::reponse).toList();
    }

    // --- Contrôle et enregistrement ---

    public Verification verifier(IndisponibiliteRequete requete) {
        Map<String, String> erreurs = new LinkedHashMap<>();
        Ressource ressource = requete.ressourceId() == null ? null
                : ressourceRepository.findById(requete.ressourceId()).filter(trouvee -> !trouvee.isArchivee()).orElse(null);
        if (ressource == null) {
            erreurs.put("ressourceId", "Choisissez une ressource de la liste.");
        }
        LocalDate aujourdhui = LocalDate.now(horloge);
        if (requete.debut() == null) {
            erreurs.put("debut", "Indiquez le premier jour.");
        } else if (requete.debut().isBefore(aujourdhui)) {
            erreurs.put("debut", "La période ne peut pas commencer dans le passé.");
        }
        if (requete.fin() == null) {
            erreurs.put("fin", "Indiquez le dernier jour.");
        } else if (requete.debut() != null && requete.fin().isBefore(requete.debut())) {
            erreurs.put("fin", "Le dernier jour doit être le même jour ou après le premier.");
        } else if (requete.debut() != null && requete.fin().isAfter(requete.debut().plusDays(366))) {
            erreurs.put("fin", "Une période dure un an au plus.");
        }
        if (requete.motif() == null) {
            erreurs.put("motif", "Choisissez le motif.");
        }
        if (requete.detail() != null && requete.detail().length() > 300) {
            erreurs.put("detail", "300 caractères au maximum.");
        }
        if (!erreurs.isEmpty()) {
            return new Verification(erreurs, List.of());
        }
        List<Indisponibilite> chevauchements = indisponibiliteRepository
                .findByRessourceIdAndAnnuleeFalseAndDebutLessThanEqualAndFinGreaterThanEqual(ressource.getId(), requete.fin(), requete.debut());
        if (!chevauchements.isEmpty()) {
            Indisponibilite autre = chevauchements.getFirst();
            erreurs.put("debut", ressource.getCode() + " est déjà indisponible du " + autre.getDebut().format(FORMAT_DATE)
                    + " au " + autre.getFin().format(FORMAT_DATE) + " (" + autre.getMotif().getLibelle().toLowerCase() + ").");
        }
        return new Verification(erreurs, tourneesConcernees(ressource.getId(), requete.debut(), requete.fin()));
    }

    public IndisponibiliteReponse creer(IndisponibiliteRequete requete, Utilisateur auteur) {
        Verification verification = verifier(requete);
        if (!verification.erreurs().isEmpty()) {
            boolean chevauchement = verification.erreurs().getOrDefault("debut", "").contains("déjà indisponible");
            throw new ErreurMetierException(chevauchement ? HttpStatus.CONFLICT : HttpStatus.BAD_REQUEST,
                    chevauchement ? "INDISPONIBILITE_EN_DOUBLE" : "DONNEES_INVALIDES",
                    verification.erreurs().values().iterator().next(), verification.erreurs());
        }
        Ressource ressource = ressourceRepository.findById(requete.ressourceId()).orElseThrow();
        Indisponibilite periode = new Indisponibilite();
        periode.setRessourceId(ressource.getId());
        periode.setCodeRessource(ressource.getCode());
        periode.setTypeRessource(ressource.getType());
        periode.setNomRessource(ressource.getNom());
        periode.setDebut(requete.debut());
        periode.setFin(requete.fin());
        periode.setMotif(requete.motif());
        periode.setDetail(requete.detail() == null || requete.detail().isBlank() ? null : requete.detail().trim());
        periode.setAuteurId(auteur.getId());
        periode.setNomAuteur(auteur.getNomComplet());
        periode.setDateCreation(horloge.instant());
        Indisponibilite enregistree = indisponibiliteRepository.save(periode);

        IndisponibiliteReponse reponse = reponse(enregistree);
        if (!reponse.tournees().isEmpty()) {
            notificationService.notifierRole(Role.RESPONSABLE_COLLECTE, NouvelleNotification.simple(CategorieNotification.ALERTE,
                    ressource.getCode() + " indisponible", ressource.getCode() + " (" + enregistree.getMotif().getLibelle().toLowerCase()
                            + ") du " + enregistree.getDebut().format(FORMAT_DATE) + " au " + enregistree.getFin().format(FORMAT_DATE)
                            + " est affecté à " + String.join(", ", reponse.tournees().stream().map(TourneeConcernee::numero).toList())
                            + " : la logistique va le remplacer.", "/collecte/tournees"));
        }
        return reponse;
    }

    public IndisponibiliteReponse annuler(String id) {
        Indisponibilite periode = indisponibiliteRepository.findById(id).orElseThrow(() ->
                new ErreurMetierException(HttpStatus.NOT_FOUND, "INDISPONIBILITE_INTROUVABLE", "Cette période n'existe pas."));
        periode.setAnnulee(true);
        return reponse(indisponibiliteRepository.save(periode));
    }

    // --- Outils ---

    /** Tournées planifiées ou en cours qui utilisent la ressource pendant la période. */
    List<TourneeConcernee> tourneesConcernees(String ressourceId, LocalDate debut, LocalDate fin) {
        return mongoTemplate.find(Query.query(where("affectations.ressourceId").is(ressourceId).and("date").gte(debut).lte(fin)
                        .and("statut").in(REMPLACABLES)).with(Sort.by("date", "numero")), Tournee.class).stream()
                .map(TourneeConcernee::depuis).toList();
    }

    private IndisponibiliteReponse reponse(Indisponibilite periode) {
        return new IndisponibiliteReponse(periode.getId(), periode.getRessourceId(), periode.getCodeRessource(),
                periode.getTypeRessource(), periode.getTypeRessource().getLibelle(), periode.getNomRessource(), periode.getDebut(),
                periode.getFin(), periode.getMotif(), periode.getMotif().getLibelle(), periode.getDetail(), periode.getNomAuteur(),
                periode.isAnnulee() ? List.of() : tourneesConcernees(periode.getRessourceId(), periode.getDebut(), periode.getFin()));
    }
}
