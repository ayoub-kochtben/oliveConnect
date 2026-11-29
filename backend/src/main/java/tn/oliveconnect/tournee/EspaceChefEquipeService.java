package tn.oliveconnect.tournee;

import static org.springframework.data.mongodb.core.query.Criteria.where;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import tn.oliveconnect.alerte.AlerteRepository;
import tn.oliveconnect.alerte.StatutAlerte;
import tn.oliveconnect.common.exception.ErreurMetierException;
import tn.oliveconnect.demande.DemandeRecolte;
import tn.oliveconnect.demande.DemandeRecolteRepository;
import tn.oliveconnect.demande.StatutDemande;
import tn.oliveconnect.notification.CategorieNotification;
import tn.oliveconnect.notification.NotificationService;
import tn.oliveconnect.notification.NouvelleNotification;
import tn.oliveconnect.ressource.TypeRessource;
import tn.oliveconnect.utilisateur.Role;
import tn.oliveconnect.utilisateur.StatutCompte;
import tn.oliveconnect.utilisateur.Utilisateur;
import tn.oliveconnect.utilisateur.UtilisateurRepository;
import tn.oliveconnect.verger.StatutRecolte;
import tn.oliveconnect.verger.Verger;
import tn.oliveconnect.verger.VergerRepository;

/**
 * Espace du chef d'équipe de récolte (cas d'utilisation « consulter ses tournées », « démarrer une tournée »,
 * « mettre à jour l'avancement et les quantités », « mettre à jour l'état du verger », « livrer au pressoir »).
 *
 * Règles :
 * - un chef d'équipe n'agit que sur ses tournées ; l'administrateur peut agir sur toutes (il peut tout faire) ;
 * - une tournée ne démarre que le jour prévu, et seulement si elle est planifiée ;
 * - la saisie se fait sur une tournée en cours : quantité de 0 à trois fois l'estimation, avancement de 0 à 100 % ;
 * - la livraison n'est possible que lorsque chaque verger encore dans la tournée est « récolté » ;
 * - une ressource absente au départ ou un problème de ressource prévient la logistique et la collecte.
 * Choix retenus : « livrée » veut dire « en route vers le pressoir » ; le chef ne change pas de pressoir ; un verger
 * passe « en récolte » à la première saisie (et non au départ de la tournée) ; l'agriculteur est prévenu au plus une
 * fois toutes les 10 minutes par verger, et toujours quand son verger change d'état.
 */
@Service
@RequiredArgsConstructor
public class EspaceChefEquipeService {

    /** Délai minimal entre deux notifications d'avancement envoyées à un même agriculteur pour un même verger. */
    static final Duration INTERVALLE_NOTIFICATIONS = Duration.ofMinutes(10);

    private static final Set<StatutRecolte> ETATS_SAISISSABLES = EnumSet.of(StatutRecolte.MUR, StatutRecolte.EN_RECOLTE,
            StatutRecolte.RECOLTE);

    public enum Periode { AUJOURDHUI, A_VENIR, TERMINEES }

    // --- Requêtes ---

    /** Une ressource cochée au départ. Les ressources absentes de la liste sont considérées présentes. */
    public record ControleRequete(String ressourceId, Boolean present, String commentaire) {
    }

    /** Ouvriers présents d'une équipe (nom tel qu'affiché dans la tournée). */
    public record PresenceRequete(String nomEquipe, Integer presents) {
    }

    public record DepartRequete(List<ControleRequete> controles, List<PresenceRequete> presences, String commentaire) {
    }

    public record SaisieRequete(Integer quantiteRecolteeKg, Integer avancementPourcent, StatutRecolte statutVerger) {
    }

    public record ProblemeRequete(TypeProbleme type, String ressourceId, Integer ordreEtape, String description) {
    }

    // --- Réponses ---

    /** Fiche d'un verger de la tournée, pour aller le récolter. */
    public record FicheVerger(int ordre, String vergerId, String code, String nom, Double latitude, Double longitude,
            String libelleDelegation, String nomVariete, double superficieHa, int nombreArbres, Integer niveauMaturite,
            StatutRecolte statutRecolte, String libelleStatutRecolte, String nomAgriculteur, String telephoneAgriculteur,
            String numeroDemande, String libelleType, int quantiteEstimeeKg, String commentaireDemande,
            List<SignalementOuvert> signalements) {
    }

    public record SignalementOuvert(String numero, String libelleType, String description, Instant dateCreation) {
    }

    private final TourneeRepository tourneeRepository;
    private final DemandeRecolteRepository demandeRepository;
    private final VergerRepository vergerRepository;
    private final AlerteRepository alerteRepository;
    private final UtilisateurRepository utilisateurRepository;
    private final NotificationService notificationService;
    private final MongoTemplate mongoTemplate;
    private final Clock horloge;

    // --- Lecture ---

    public List<TourneeReponse> mesTournees(Utilisateur chef, Periode periode) {
        LocalDate aujourdhui = LocalDate.now(horloge);
        Criteria criteres = chef.getRole() == Role.ADMINISTRATEUR ? where("numero").exists(true) : where("chefEquipeId").is(chef.getId());
        Sort tri = Sort.by("date", "numero");
        switch (periode) {
            case AUJOURDHUI -> criteres = criteres.and("date").is(aujourdhui).and("statut").ne(StatutTournee.ANNULEE);
            case A_VENIR -> criteres = criteres.and("date").gt(aujourdhui).and("statut").is(StatutTournee.PLANIFIEE);
            case TERMINEES -> {
                criteres = criteres.orOperator(
                        where("statut").in(StatutTournee.CLOTUREE, StatutTournee.ANNULEE),
                        where("date").lt(aujourdhui));
                tri = Sort.by(Sort.Direction.DESC, "date", "numero");
            }
        }
        Query requete = Query.query(criteres).with(tri);
        if (periode == Periode.TERMINEES) {
            requete.limit(30);
        }
        return mongoTemplate.find(requete, Tournee.class).stream().map(TourneeReponse::depuis).toList();
    }

    public TourneeReponse consulter(String tourneeId, Utilisateur chef) {
        return TourneeReponse.depuis(maTournee(tourneeId, chef));
    }

    public FicheVerger ficheVerger(String tourneeId, int ordre, Utilisateur chef) {
        Tournee tournee = maTournee(tourneeId, chef);
        Tournee.Etape etape = etape(tournee, ordre);
        Verger verger = vergerRepository.findById(etape.vergerId()).orElseThrow(() ->
                new ErreurMetierException(HttpStatus.NOT_FOUND, "VERGER_INTROUVABLE", "Ce verger n'existe plus."));
        Utilisateur agriculteur = utilisateurRepository.findById(etape.agriculteurId()).orElse(null);
        String commentaire = demandeRepository.findById(etape.demandeId()).map(DemandeRecolte::getCommentaire).orElse(null);
        List<SignalementOuvert> signalements = alerteRepository
                .findByVergerIdAndStatutIn(verger.getId(), List.of(StatutAlerte.OUVERTE, StatutAlerte.PRISE_EN_CHARGE)).stream()
                .map(alerte -> new SignalementOuvert(alerte.getNumero(), alerte.getType().getLibelle(), alerte.getDescription(),
                        alerte.getDateCreation()))
                .toList();
        return new FicheVerger(etape.ordre(), verger.getId(), verger.getCode(), verger.getNom(),
                verger.getLocalisation() == null ? null : verger.getLocalisation().getY(),
                verger.getLocalisation() == null ? null : verger.getLocalisation().getX(),
                verger.getDelegation() == null ? null : verger.getDelegation().getLibelle(), verger.getNomVariete(),
                verger.getSuperficieHa(), verger.getNombreArbres(), verger.getNiveauMaturite(), verger.getStatutRecolte(),
                verger.getStatutRecolte().getLibelle(), etape.nomAgriculteur(),
                agriculteur == null ? null : agriculteur.getTelephone(), etape.numeroDemande(), etape.type().getLibelle(),
                etape.quantiteEstimeeKg(), commentaire, signalements);
    }

    // --- Démarrer ---

    public TourneeReponse demarrer(String tourneeId, DepartRequete requete, Utilisateur chef) {
        Tournee tournee = maTournee(tourneeId, chef);
        if (tournee.getStatut() != StatutTournee.PLANIFIEE) {
            throw conflit("TOURNEE_DEJA_DEMARREE", "La tournée " + tournee.getNumero() + " est "
                    + tournee.getStatut().getLibelle().toLowerCase(Locale.FRENCH) + " : elle ne peut plus être démarrée.");
        }
        LocalDate aujourdhui = LocalDate.now(horloge);
        if (!tournee.getDate().equals(aujourdhui)) {
            throw conflit("TOURNEE_PAS_AUJOURDHUI", "La tournée " + tournee.getNumero() + " est prévue le "
                    + PlanificationService.jour(tournee.getDate()) + " : elle ne peut être démarrée que ce jour-là.");
        }
        Instant maintenant = horloge.instant();

        // Contrôle des ressources (hors ouvriers, comptés par équipe)
        Map<String, ControleRequete> controles = new LinkedHashMap<>();
        if (requete != null && requete.controles() != null) {
            requete.controles().forEach(controle -> controles.put(controle.ressourceId(), controle));
        }
        List<Tournee.ControleDepart> resultat = new ArrayList<>();
        List<Tournee.Affectation> absentes = new ArrayList<>();
        for (Tournee.Affectation affectation : tournee.getAffectations()) {
            if (affectation.type() == TypeRessource.OUVRIER) {
                continue;
            }
            ControleRequete controle = controles.get(affectation.ressourceId());
            boolean present = controle == null || !Boolean.FALSE.equals(controle.present());
            String commentaire = controle == null ? null : nettoyer(controle.commentaire());
            resultat.add(new Tournee.ControleDepart(affectation.ressourceId(), affectation.code(), affectation.type(), present, commentaire));
            if (!present) {
                absentes.add(affectation);
            }
        }
        tournee.setControlesDepart(resultat);

        // Ouvriers présents par équipe : jamais plus que prévu
        Map<String, Integer> prevus = new LinkedHashMap<>();
        tournee.getAffectations().stream().filter(affectation -> affectation.type() == TypeRessource.OUVRIER)
                .forEach(ouvrier -> prevus.merge(nomEquipe(ouvrier), 1, Integer::sum));
        Map<String, Integer> declares = new LinkedHashMap<>();
        if (requete != null && requete.presences() != null) {
            requete.presences().stream().filter(presence -> presence.presents() != null)
                    .forEach(presence -> declares.put(presence.nomEquipe(), presence.presents()));
        }
        List<Tournee.PresenceEquipe> presences = new ArrayList<>();
        prevus.forEach((equipe, nombre) -> presences.add(new Tournee.PresenceEquipe(equipe, nombre,
                Math.clamp(declares.getOrDefault(equipe, nombre), 0, nombre))));
        tournee.setPresences(presences);
        tournee.setCommentaireDepart(requete == null ? null : nettoyer(requete.commentaire()));
        tournee.setDateDepart(maintenant);

        for (Tournee.Affectation absente : absentes) {
            tournee.getProblemes().add(new Tournee.Probleme(identifiant(), TypeProbleme.RESSOURCE_ABSENTE, absente.ressourceId(),
                    absente.code(), null, null, absente.code() + " (" + absente.nom() + ") absente au départ",
                    maintenant, chef.getId(), chef.getNomComplet(), false, null, null, null));
        }
        tournee.changerStatut(StatutTournee.EN_COURS, maintenant, chef.getId(), tournee.getCommentaireDepart());
        Tournee enregistree = tourneeRepository.save(tournee);

        // Chaque demande passe « en cours » et son agriculteur est prévenu
        for (Tournee.Etape etape : enregistree.etapesActives()) {
            demandeRepository.findById(etape.demandeId())
                    .filter(demande -> demande.getStatut() == StatutDemande.PLANIFIEE)
                    .ifPresent(demande -> {
                        demande.changerStatut(StatutDemande.EN_COURS, maintenant, chef.getId(),
                                "Tournée " + enregistree.getNumero() + " démarrée");
                        demandeRepository.save(demande);
                        notificationService.notifierPersonne(demande.getAgriculteurId(), NouvelleNotification.simple(
                                        CategorieNotification.COLLECTE, "Collecte en cours · " + demande.getNomVerger(),
                                        "L'équipe de " + enregistree.getNomChefEquipe() + " est partie (tournée "
                                                + enregistree.getNumero() + "). Vous serez prévenu de l'avancement.",
                                        "/agriculteur/demandes")
                                .avecSms("OliveConnect : l'équipe de récolte est en route vers votre verger "
                                        + demande.getNomVerger() + " (tournée " + enregistree.getNumero() + ")."));
                    });
        }
        if (!absentes.isEmpty()) {
            prevenirLogistiqueEtCollecte(enregistree, "Ressource absente · " + enregistree.getNumero(),
                    String.join(", ", absentes.stream().map(Tournee.Affectation::code).toList())
                            + " absente(s) au départ de la tournée " + enregistree.getNumero() + " (" + enregistree.getNomChefEquipe() + ").");
        }
        notificationService.notifierRole(Role.RESPONSABLE_COLLECTE, NouvelleNotification.simple(CategorieNotification.COLLECTE,
                "Tournée " + enregistree.getNumero() + " démarrée", enregistree.getNomChefEquipe() + " · "
                        + enregistree.etapesActives().size() + " verger(s)", "/collecte/tournees"));
        return TourneeReponse.depuis(enregistree);
    }

    // --- Saisie sur le terrain ---

    public TourneeReponse saisir(String tourneeId, int ordre, SaisieRequete requete, Utilisateur chef) {
        Tournee tournee = maTournee(tourneeId, chef);
        exigerEnCours(tournee);
        Tournee.Etape etape = etape(tournee, ordre);
        if (etape.estRetiree()) {
            throw conflit("VERGER_RETIRE", etape.nomVerger() + " a été retiré de la tournée.");
        }
        Map<String, String> erreurs = new LinkedHashMap<>();
        int quantite = requete.quantiteRecolteeKg() == null ? 0 : requete.quantiteRecolteeKg();
        int maximum = Math.max(etape.quantiteEstimeeKg() * 3, 1000);
        if (requete.quantiteRecolteeKg() == null) {
            erreurs.put("quantiteRecolteeKg", "Indiquez la quantité récoltée (0 si rien n'est encore récolté).");
        } else if (quantite < 0) {
            erreurs.put("quantiteRecolteeKg", "La quantité ne peut pas être négative.");
        } else if (quantite > maximum) {
            erreurs.put("quantiteRecolteeKg", "Plus de trois fois l'estimation (" + etape.quantiteEstimeeKg()
                    + " kg) : vérifiez la quantité saisie.");
        }
        int avancement = requete.avancementPourcent() == null ? 0 : requete.avancementPourcent();
        if (avancement < 0 || avancement > 100) {
            erreurs.put("avancementPourcent", "L'avancement est compris entre 0 et 100 %.");
        }
        StatutRecolte etat = requete.statutVerger() == null ? StatutRecolte.EN_RECOLTE : requete.statutVerger();
        if (!ETATS_SAISISSABLES.contains(etat)) {
            erreurs.put("statutVerger", "Choisissez : mûr, en récolte ou récolté.");
        }
        if (!erreurs.isEmpty()) {
            throw new ErreurMetierException(HttpStatus.BAD_REQUEST, "DONNEES_INVALIDES", erreurs.values().iterator().next(), erreurs);
        }
        if (etat == StatutRecolte.RECOLTE) {
            avancement = 100;
        } else if (avancement == 100) {
            etat = StatutRecolte.RECOLTE;
        }

        Instant maintenant = horloge.instant();
        boolean changementEtat = etape.statutVerger() != etat;
        boolean prevenir = changementEtat || etape.derniereNotification() == null
                || Duration.between(etape.derniereNotification(), maintenant).compareTo(INTERVALLE_NOTIFICATIONS) >= 0;
        Tournee.Etape nouvelle = etape.avecSaisie(quantite, avancement, etat, prevenir ? maintenant : etape.derniereNotification());
        tournee.setEtapes(tournee.getEtapes().stream().map(existante -> existante.ordre() == ordre ? nouvelle : existante).toList());
        Tournee enregistree = tourneeRepository.save(tournee);

        StatutRecolte etatVerger = etat;
        vergerRepository.findById(etape.vergerId()).filter(verger -> verger.getStatutRecolte() != etatVerger).ifPresent(verger -> {
            verger.setStatutRecolte(etatVerger);
            vergerRepository.save(verger);
        });
        if (prevenir) {
            notificationService.notifierPersonne(etape.agriculteurId(), NouvelleNotification.simple(CategorieNotification.COLLECTE,
                    (etat == StatutRecolte.RECOLTE ? "Récolte terminée · " : "Récolte en cours · ") + etape.nomVerger(),
                    PlanificationService.kilos(quantite) + " récoltés · " + avancement + " % · tournée " + enregistree.getNumero(),
                    "/agriculteur/demandes"));
        }
        return TourneeReponse.depuis(enregistree);
    }

    /** Retire un verger de la tournée en cours ; sa demande redevient « validée » pour être replanifiée. */
    public TourneeReponse retirerVerger(String tourneeId, int ordre, String motif, Utilisateur chef) {
        Tournee tournee = maTournee(tourneeId, chef);
        exigerEnCours(tournee);
        Tournee.Etape etape = etape(tournee, ordre);
        if (etape.estRetiree()) {
            throw conflit("VERGER_RETIRE", etape.nomVerger() + " a déjà été retiré de la tournée.");
        }
        if (tournee.etapesActives().size() == 1) {
            throw conflit("DERNIER_VERGER", "C'est le dernier verger de la tournée : signalez plutôt un problème au responsable de collecte.");
        }
        String motifNettoye = motif.trim();
        Instant maintenant = horloge.instant();
        tournee.setEtapes(tournee.getEtapes().stream()
                .map(existante -> existante.ordre() == ordre ? existante.retirer(motifNettoye) : existante).toList());
        Tournee enregistree = tourneeRepository.save(tournee);

        demandeRepository.findById(etape.demandeId())
                .filter(demande -> demande.getStatut() == StatutDemande.EN_COURS || demande.getStatut() == StatutDemande.PLANIFIEE)
                .ifPresent(demande -> {
                    demande.retirerDeLaTournee();
                    demande.changerStatut(StatutDemande.VALIDEE, maintenant, chef.getId(),
                            "Retiré de la tournée " + enregistree.getNumero() + " : " + motifNettoye);
                    demandeRepository.save(demande);
                    notificationService.notifierPersonne(demande.getAgriculteurId(), NouvelleNotification.simple(
                            CategorieNotification.COLLECTE, "Collecte reportée · " + demande.getNomVerger(),
                            "Votre verger n'a pas pu être récolté (" + motifNettoye + "). Une nouvelle date vous sera proposée.",
                            "/agriculteur/demandes"));
                });
        notificationService.notifierRole(Role.RESPONSABLE_COLLECTE, NouvelleNotification.simple(CategorieNotification.COLLECTE,
                "Verger retiré · " + enregistree.getNumero(), etape.nomVerger() + " (" + etape.numeroDemande() + ") : " + motifNettoye
                        + ". La demande est à replanifier.", "/collecte/demandes"));
        return TourneeReponse.depuis(enregistree);
    }

    // --- Problèmes ---

    public TourneeReponse signalerProbleme(String tourneeId, ProblemeRequete requete, Utilisateur chef) {
        Tournee tournee = maTournee(tourneeId, chef);
        if (!tournee.getDate().equals(LocalDate.now(horloge)) || tournee.getStatut() == StatutTournee.ANNULEE
                || tournee.getStatut() == StatutTournee.CLOTUREE) {
            throw conflit("TOURNEE_PAS_EN_COURS", "Un problème ne se signale que sur une tournée du jour qui n'est pas close.");
        }
        Map<String, String> erreurs = new LinkedHashMap<>();
        if (requete.type() == null) {
            erreurs.put("type", "Choisissez le type de problème.");
        }
        String description = nettoyer(requete.description());
        if (description == null) {
            erreurs.put("description", "Décrivez le problème en quelques mots.");
        } else if (description.length() > 500) {
            erreurs.put("description", "500 caractères au maximum.");
        }
        Tournee.Affectation ressource = null;
        if (requete.ressourceId() != null && !requete.ressourceId().isBlank()) {
            ressource = tournee.getAffectations().stream().filter(affectation -> affectation.ressourceId().equals(requete.ressourceId()))
                    .findFirst().orElse(null);
            if (ressource == null) {
                erreurs.put("ressourceId", "Cette ressource n'est pas affectée à la tournée.");
            }
        } else if (requete.type() != null && requete.type().concerneUneRessource()) {
            erreurs.put("ressourceId", "Choisissez la ressource concernée.");
        }
        Tournee.Etape etape = null;
        if (requete.ordreEtape() != null) {
            etape = tournee.getEtapes().stream().filter(candidate -> candidate.ordre() == requete.ordreEtape()).findFirst().orElse(null);
            if (etape == null) {
                erreurs.put("ordreEtape", "Ce verger ne fait pas partie de la tournée.");
            }
        }
        if (!erreurs.isEmpty()) {
            throw new ErreurMetierException(HttpStatus.BAD_REQUEST, "DONNEES_INVALIDES", erreurs.values().iterator().next(), erreurs);
        }
        Tournee.Probleme probleme = new Tournee.Probleme(identifiant(), requete.type(), ressource == null ? null : ressource.ressourceId(),
                ressource == null ? null : ressource.code(), etape == null ? null : etape.vergerId(), etape == null ? null : etape.nomVerger(),
                description, horloge.instant(), chef.getId(), chef.getNomComplet(), false, null, null, null);
        tournee.getProblemes().add(probleme);
        Tournee enregistree = tourneeRepository.save(tournee);

        String titre = probleme.type().getLibelle() + " · " + enregistree.getNumero();
        String message = (probleme.codeRessource() == null ? "" : probleme.codeRessource() + " · ")
                + (probleme.nomVerger() == null ? "" : probleme.nomVerger() + " · ") + description;
        if (probleme.type().concerneUneRessource()) {
            prevenirLogistiqueEtCollecte(enregistree, titre, message);
        } else {
            notificationService.notifierRole(Role.RESPONSABLE_COLLECTE, NouvelleNotification.simple(CategorieNotification.ALERTE,
                    titre, message, "/collecte/tournees").enPriorite());
        }
        return TourneeReponse.depuis(enregistree);
    }

    // --- Livraison ---

    public TourneeReponse livrer(String tourneeId, Utilisateur chef) {
        Tournee tournee = maTournee(tourneeId, chef);
        exigerEnCours(tournee);
        List<String> nonRecoltes = tournee.etapesActives().stream().filter(etape -> !etape.estRecoltee())
                .map(Tournee.Etape::nomVerger).toList();
        if (!nonRecoltes.isEmpty()) {
            throw conflit("VERGERS_NON_RECOLTES", "Chaque verger doit être « récolté » avant la livraison : "
                    + String.join(", ", nonRecoltes) + (nonRecoltes.size() > 1 ? " ne le sont" : " ne l'est") + " pas encore.");
        }
        Instant maintenant = horloge.instant();
        tournee.setDateLivraison(maintenant);
        tournee.changerStatut(StatutTournee.LIVREE, maintenant, chef.getId(),
                PlanificationService.kilos(tournee.quantiteRecolteeKg()) + " récoltés, en route vers " + tournee.getNomPressoir());
        Tournee enregistree = tourneeRepository.save(tournee);

        NouvelleNotification enRoute = NouvelleNotification.simple(CategorieNotification.COLLECTE,
                "Tournée " + enregistree.getNumero() + " en route",
                enregistree.getNomChefEquipe() + " · " + PlanificationService.kilos(enregistree.quantiteRecolteeKg()) + " récoltés · "
                        + enregistree.capaciteBennesKg() / 1000.0 + " t de bennes", "/pressoir");
        utilisateurRepository.findByRoleAndPressoirIdAndStatut(Role.RESPONSABLE_PRESSOIR, enregistree.getPressoirId(), StatutCompte.ACTIF)
                .forEach(responsable -> notificationService.notifierPersonne(responsable.getId(), enRoute));
        notificationService.notifierRole(Role.RESPONSABLE_COLLECTE, NouvelleNotification.simple(CategorieNotification.COLLECTE,
                enRoute.titre(), enRoute.message() + " · " + enregistree.getNomPressoir(), "/collecte/tournees"));
        return TourneeReponse.depuis(enregistree);
    }

    // --- Outils ---

    /** La tournée, si elle appartient à ce chef d'équipe (ou si c'est l'administrateur). */
    Tournee maTournee(String tourneeId, Utilisateur chef) {
        Tournee tournee = tourneeRepository.findById(tourneeId).orElseThrow(() ->
                new ErreurMetierException(HttpStatus.NOT_FOUND, "TOURNEE_INTROUVABLE", "Cette tournée n'existe pas."));
        if (chef.getRole() != Role.ADMINISTRATEUR && !chef.getId().equals(tournee.getChefEquipeId())) {
            throw new ErreurMetierException(HttpStatus.FORBIDDEN, "TOURNEE_D_UN_AUTRE_CHEF",
                    "La tournée " + tournee.getNumero() + " est confiée à un autre chef d'équipe.");
        }
        return tournee;
    }

    private static Tournee.Etape etape(Tournee tournee, int ordre) {
        return tournee.getEtapes().stream().filter(etape -> etape.ordre() == ordre).findFirst().orElseThrow(() ->
                new ErreurMetierException(HttpStatus.NOT_FOUND, "VERGER_INTROUVABLE", "Ce verger ne fait pas partie de la tournée."));
    }

    private static void exigerEnCours(Tournee tournee) {
        if (tournee.getStatut() != StatutTournee.EN_COURS) {
            throw conflit("TOURNEE_PAS_EN_COURS", tournee.getStatut() == StatutTournee.PLANIFIEE
                    ? "Démarrez d'abord la tournée " + tournee.getNumero() + "."
                    : "La tournée " + tournee.getNumero() + " est " + tournee.getStatut().getLibelle().toLowerCase(Locale.FRENCH) + ".");
        }
    }

    private void prevenirLogistiqueEtCollecte(Tournee tournee, String titre, String message) {
        NouvelleNotification notification = NouvelleNotification.simple(CategorieNotification.ALERTE, titre, message, "/logistique")
                .enPriorite();
        notificationService.notifierRole(Role.RESPONSABLE_LOGISTIQUE, notification);
        notificationService.notifierRole(Role.RESPONSABLE_COLLECTE, NouvelleNotification.simple(CategorieNotification.ALERTE,
                titre, message, "/collecte/tournees").enPriorite());
    }

    static String nomEquipe(Tournee.Affectation ouvrier) {
        return ouvrier.nomEquipe() == null ? "Ouvriers sans équipe" : ouvrier.nomEquipe();
    }

    private static String identifiant() {
        return UUID.randomUUID().toString().substring(0, 8);
    }

    private static String nettoyer(String texte) {
        return texte == null || texte.isBlank() ? null : texte.trim();
    }

    private static ErreurMetierException conflit(String code, String message) {
        return new ErreurMetierException(HttpStatus.CONFLICT, code, message);
    }
}
