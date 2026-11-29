package tn.oliveconnect.logistique;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import tn.oliveconnect.common.exception.ErreurMetierException;
import tn.oliveconnect.notification.CategorieNotification;
import tn.oliveconnect.notification.NotificationService;
import tn.oliveconnect.notification.NouvelleNotification;
import tn.oliveconnect.ressource.EquipeRepository;
import tn.oliveconnect.ressource.EtatRessource;
import tn.oliveconnect.ressource.Ressource;
import tn.oliveconnect.ressource.RessourceRepository;
import tn.oliveconnect.ressource.TypeRessource;
import tn.oliveconnect.tournee.StatutTournee;
import tn.oliveconnect.tournee.Tournee;
import tn.oliveconnect.tournee.TourneeReponse;
import tn.oliveconnect.tournee.TourneeRepository;
import tn.oliveconnect.tournee.TypeProbleme;
import tn.oliveconnect.utilisateur.Role;
import tn.oliveconnect.utilisateur.Utilisateur;

/**
 * Remplacement d'une ressource dans une tournée (règle : le responsable logistique peut remplacer une ressource d'une
 * tournée planifiée — panne, absence — et le responsable de collecte comme le chef d'équipe sont prévenus).
 * Choix retenu : le remplacement est aussi possible sur une tournée en cours (ressource absente au départ, panne sur le
 * terrain). La remplaçante est du même type, disponible ce jour-là et libre (une ressource par tournée et par jour).
 * Les problèmes signalés par le chef sur l'ancienne ressource sont alors marqués « traités ».
 */
@Service
@RequiredArgsConstructor
public class RemplacementService {

    public record Candidate(String id, String code, TypeRessource type, String libelleType, String nom, Integer capaciteKg,
            String nomEquipe) {
    }

    public record Options(TourneeReponse tournee, Tournee.Affectation ancienne, List<Candidate> candidates) {
    }

    public record RemplacementRequete(String ancienneRessourceId, String nouvelleRessourceId, String motif) {
    }

    public record TraitementRequete(String reponse, LocalDate indisponibleJusquAu) {
    }

    private final RessourceRepository ressourceRepository;
    private final EquipeRepository equipeRepository;
    private final IndisponibiliteService indisponibiliteService;
    private final IndisponibiliteRepository indisponibiliteRepository;
    private final NotificationService notificationService;
    private final MongoTemplate mongoTemplate;
    private final TourneeRepository tourneeRepository;
    private final Clock horloge;

    public Options options(String tourneeId, String ressourceId) {
        Tournee tournee = remplacable(tourneeId);
        Tournee.Affectation ancienne = affectation(tournee, ressourceId);
        return new Options(TourneeReponse.depuis(tournee), ancienne, candidates(tournee.getDate(), ancienne.type()));
    }

    public TourneeReponse remplacer(String tourneeId, RemplacementRequete requete, Utilisateur auteur) {
        Tournee tournee = remplacable(tourneeId);
        Tournee.Affectation ancienne = affectation(tournee, requete.ancienneRessourceId());
        String motif = requete.motif() == null || requete.motif().isBlank() ? null : requete.motif().trim();
        if (motif == null) {
            throw erreurChamp("motif", "Indiquez le motif du remplacement (envoyé au chef d'équipe).");
        }
        if (motif.length() > 300) {
            throw erreurChamp("motif", "300 caractères au maximum.");
        }
        Candidate nouvelle = candidates(tournee.getDate(), ancienne.type()).stream()
                .filter(candidate -> candidate.id().equals(requete.nouvelleRessourceId())).findFirst()
                .orElseThrow(() -> new ErreurMetierException(HttpStatus.CONFLICT, "RESSOURCE_NON_LIBRE",
                        "Cette ressource n'est pas libre le " + tournee.getDate().format(IndisponibiliteService.FORMAT_DATE)
                                + " (déjà affectée à une autre tournée, indisponible ou d'un autre type)."));
        Ressource ressource = ressourceRepository.findById(nouvelle.id()).orElseThrow();
        Instant maintenant = horloge.instant();

        tournee.setAffectations(new ArrayList<>(tournee.getAffectations().stream()
                .map(affectation -> affectation.ressourceId().equals(ancienne.ressourceId())
                        ? new Tournee.Affectation(ressource.getId(), ressource.getType(), ressource.getCode(), ressource.getNom(),
                                ressource.getType() == TypeRessource.BENNE ? ressource.getCapaciteKg() : null, nouvelle.nomEquipe())
                        : affectation)
                .toList()));
        tournee.getRemplacements().add(new Tournee.Remplacement(ancienne.ressourceId(), ancienne.code(), ressource.getId(),
                ressource.getCode(), ressource.getType(), motif, maintenant, auteur.getId(), auteur.getNomComplet()));
        tournee.setProblemes(new ArrayList<>(tournee.getProblemes().stream()
                .map(probleme -> !probleme.traite() && ancienne.ressourceId().equals(probleme.ressourceId())
                        ? probleme.traiter(maintenant, auteur.getNomComplet(), "Remplacée par " + ressource.getCode())
                        : probleme)
                .toList()));
        Tournee enregistree = tourneeRepository.save(tournee);

        String message = ancienne.code() + " remplacé par " + ressource.getCode() + " (" + motif + ") · tournée "
                + enregistree.getNumero() + " du " + enregistree.getDate().format(IndisponibiliteService.FORMAT_DATE);
        notificationService.notifierPersonne(enregistree.getChefEquipeId(), NouvelleNotification.simple(CategorieNotification.COLLECTE,
                "Ressource remplacée · " + enregistree.getNumero(), message, "/chef-equipe"));
        notificationService.notifierRole(Role.RESPONSABLE_COLLECTE, NouvelleNotification.simple(CategorieNotification.COLLECTE,
                "Ressource remplacée · " + enregistree.getNumero(), message, "/collecte/tournees"));
        return TourneeReponse.depuis(enregistree);
    }

    /**
     * Problème signalé par le chef d'équipe, pris en compte par la logistique : réponse envoyée au chef et, pour une panne,
     * période d'indisponibilité de la ressource d'aujourd'hui jusqu'au jour indiqué.
     */
    public TourneeReponse traiterProbleme(String tourneeId, String identifiant, TraitementRequete requete, Utilisateur auteur) {
        Tournee tournee = tourneeRepository.findById(tourneeId).orElseThrow(() ->
                new ErreurMetierException(HttpStatus.NOT_FOUND, "TOURNEE_INTROUVABLE", "Cette tournée n'existe pas."));
        Tournee.Probleme probleme = tournee.getProblemes().stream().filter(candidat -> candidat.identifiant().equals(identifiant))
                .findFirst().orElseThrow(() -> new ErreurMetierException(HttpStatus.NOT_FOUND, "PROBLEME_INTROUVABLE",
                        "Ce problème n'existe pas."));
        if (probleme.traite()) {
            throw new ErreurMetierException(HttpStatus.CONFLICT, "PROBLEME_DEJA_TRAITE", "Ce problème a déjà été traité.");
        }
        String reponse = requete.reponse() == null || requete.reponse().isBlank() ? null : requete.reponse().trim();
        LocalDate aujourdhui = LocalDate.now(horloge);
        if (requete.indisponibleJusquAu() != null && probleme.ressourceId() != null) {
            if (requete.indisponibleJusquAu().isBefore(aujourdhui)) {
                throw erreurChamp("indisponibleJusquAu", "Le dernier jour d'indisponibilité ne peut pas être dans le passé.");
            }
            boolean dejaDeclaree = !indisponibiliteRepository.findByRessourceIdAndAnnuleeFalseAndDebutLessThanEqualAndFinGreaterThanEqual(
                    probleme.ressourceId(), requete.indisponibleJusquAu(), aujourdhui).isEmpty();
            if (!dejaDeclaree) {
                indisponibiliteService.creer(new IndisponibiliteService.IndisponibiliteRequete(probleme.ressourceId(), aujourdhui,
                        requete.indisponibleJusquAu(), probleme.type() == TypeProbleme.PANNE_RESSOURCE
                                ? MotifIndisponibilite.PANNE : MotifIndisponibilite.AUTRE, probleme.description()), auteur);
            }
        }
        Tournee aJour = tourneeRepository.findById(tourneeId).orElseThrow();
        aJour.setProblemes(new ArrayList<>(aJour.getProblemes().stream()
                .map(candidat -> candidat.identifiant().equals(identifiant)
                        ? candidat.traiter(horloge.instant(), auteur.getNomComplet(), reponse) : candidat)
                .toList()));
        Tournee enregistree = tourneeRepository.save(aJour);
        notificationService.notifierPersonne(enregistree.getChefEquipeId(), NouvelleNotification.simple(CategorieNotification.ALERTE,
                "Problème pris en compte · " + enregistree.getNumero(),
                probleme.type().getLibelle() + (probleme.codeRessource() == null ? "" : " · " + probleme.codeRessource())
                        + (reponse == null ? "" : " : " + reponse), "/chef-equipe"));
        return TourneeReponse.depuis(enregistree);
    }

    // --- Outils ---

    /** Ressources du même type, disponibles ce jour-là et libres (aucune tournée active ne les utilise). */
    List<Candidate> candidates(LocalDate date, TypeRessource type) {
        Set<String> occupees = new HashSet<>();
        mongoTemplate.find(Query.query(Criteria.where("date").is(date).and("statut").in(StatutTournee.ACTIVES)), Tournee.class)
                .forEach(tournee -> tournee.getAffectations().forEach(affectation -> occupees.add(affectation.ressourceId())));
        Set<String> indisponibles = indisponibiliteService.indisponiblesLe(date);
        Map<String, String> equipes = new LinkedHashMap<>();
        equipeRepository.findAll().forEach(equipe -> equipes.put(equipe.getId(), equipe.getNom()));
        return mongoTemplate.find(Query.query(Criteria.where("archivee").is(false).and("type").is(type)
                        .and("etat").is(EtatRessource.DISPONIBLE)).with(Sort.by("code")), Ressource.class).stream()
                .filter(ressource -> !occupees.contains(ressource.getId()) && !indisponibles.contains(ressource.getId()))
                .map(ressource -> new Candidate(ressource.getId(), ressource.getCode(), ressource.getType(), ressource.getType().getLibelle(),
                        ressource.getNom(), ressource.getCapaciteKg(), ressource.getEquipeId() == null ? null : equipes.get(ressource.getEquipeId())))
                .toList();
    }

    private Tournee remplacable(String tourneeId) {
        Tournee tournee = tourneeRepository.findById(tourneeId).orElseThrow(() ->
                new ErreurMetierException(HttpStatus.NOT_FOUND, "TOURNEE_INTROUVABLE", "Cette tournée n'existe pas."));
        if (!IndisponibiliteService.REMPLACABLES.contains(tournee.getStatut())) {
            throw new ErreurMetierException(HttpStatus.CONFLICT, "TOURNEE_NON_MODIFIABLE", "La tournée " + tournee.getNumero()
                    + " est " + tournee.getStatut().getLibelle().toLowerCase(Locale.FRENCH) + " : ses ressources ne changent plus.");
        }
        return tournee;
    }

    private static Tournee.Affectation affectation(Tournee tournee, String ressourceId) {
        return tournee.getAffectations().stream().filter(affectation -> affectation.ressourceId().equals(ressourceId)).findFirst()
                .orElseThrow(() -> erreurChamp("ancienneRessourceId", "Cette ressource n'est pas affectée à la tournée " + tournee.getNumero() + "."));
    }

    private static ErreurMetierException erreurChamp(String champ, String message) {
        return new ErreurMetierException(HttpStatus.BAD_REQUEST, "DONNEES_INVALIDES", message, Map.of(champ, message));
    }
}
