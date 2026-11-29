package tn.oliveconnect.logistique;

import java.time.Clock;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import tn.oliveconnect.common.exception.ErreurMetierException;
import tn.oliveconnect.compteur.CompteurService;
import tn.oliveconnect.ressource.Ressource;
import tn.oliveconnect.ressource.RessourceRepository;
import tn.oliveconnect.ressource.TypeRessource;
import tn.oliveconnect.utilisateur.Utilisateur;

/**
 * Approvisionnements du responsable logistique (cas « gérer les approvisionnements ») : stock du matériel avec un seuil,
 * et commandes suivies de « à commander » à « reçue ».
 * Règles : une commande reçue ajoute sa quantité au stock du matériel ; une commande reçue ou annulée ne change plus ;
 * un matériel dont le stock est sous son seuil apparaît « à traiter » sur l'accueil de la logistique.
 */
@Service
@RequiredArgsConstructor
public class ApprovisionnementService {

    public record CommandeRequete(String materielId, String designation, Integer quantite, String fournisseur,
            LocalDate dateLivraisonPrevue, Boolean dejaCommandee) {
    }

    public record CommandeReponse(String id, String numero, String materielId, String codeMateriel, String designation, int quantite,
            String fournisseur, StatutApprovisionnement statut, String libelleStatut, LocalDate dateDemande,
            LocalDate dateLivraisonPrevue, LocalDate dateReception, String nomAuteur) {

        static CommandeReponse depuis(Approvisionnement commande) {
            return new CommandeReponse(commande.getId(), commande.getNumero(), commande.getMaterielId(), commande.getCodeMateriel(),
                    commande.getDesignation(), commande.getQuantite(), commande.getFournisseur(), commande.getStatut(),
                    commande.getStatut().getLibelle(), commande.getDateDemande(), commande.getDateLivraisonPrevue(),
                    commande.getDateReception(), commande.getNomAuteur());
        }
    }

    /** Un matériel et son stock. */
    public record Stock(String id, String code, String nom, int quantite, Integer seuilStock, boolean sousLeSeuil, int enCommande) {
    }

    private final ApprovisionnementRepository repository;
    private final RessourceRepository ressourceRepository;
    private final CompteurService compteurService;
    private final MongoTemplate mongoTemplate;
    private final Clock horloge;

    public List<CommandeReponse> commandes() {
        return repository.findAllByOrderByDateDemandeDescNumeroDesc().stream().map(CommandeReponse::depuis).toList();
    }

    public List<Stock> stocks() {
        Map<String, Integer> enCommande = new LinkedHashMap<>();
        mongoTemplate.find(Query.query(Criteria.where("statut").in(StatutApprovisionnement.A_COMMANDER, StatutApprovisionnement.COMMANDEE)
                .and("materielId").ne(null)), Approvisionnement.class)
                .forEach(commande -> enCommande.merge(commande.getMaterielId(), commande.getQuantite(), Integer::sum));
        return mongoTemplate.find(Query.query(Criteria.where("type").is(TypeRessource.MATERIEL).and("archivee").is(false))
                .with(Sort.by("code")), Ressource.class).stream()
                .map(materiel -> {
                    int quantite = materiel.getQuantite() == null ? 0 : materiel.getQuantite();
                    return new Stock(materiel.getId(), materiel.getCode(), materiel.getNom(), quantite, materiel.getSeuilStock(),
                            materiel.getSeuilStock() != null && quantite < materiel.getSeuilStock(), enCommande.getOrDefault(materiel.getId(), 0));
                })
                .toList();
    }

    public Stock changerSeuil(String materielId, Integer seuil) {
        Ressource materiel = materiel(materielId);
        if (seuil != null && (seuil < 0 || seuil > 100_000)) {
            throw erreurChamp("seuilStock", "Le seuil est compris entre 0 et 100 000.");
        }
        materiel.setSeuilStock(seuil);
        ressourceRepository.save(materiel);
        return stocks().stream().filter(stock -> stock.id().equals(materielId)).findFirst().orElseThrow();
    }

    public CommandeReponse creer(CommandeRequete requete, Utilisateur auteur) {
        Map<String, String> erreurs = new LinkedHashMap<>();
        Ressource materiel = null;
        if (requete.materielId() != null && !requete.materielId().isBlank()) {
            materiel = ressourceRepository.findById(requete.materielId())
                    .filter(trouve -> trouve.getType() == TypeRessource.MATERIEL && !trouve.isArchivee()).orElse(null);
            if (materiel == null) {
                erreurs.put("materielId", "Choisissez un matériel de la liste.");
            }
        }
        String designation = requete.designation() == null || requete.designation().isBlank()
                ? (materiel == null ? null : materiel.getNom()) : requete.designation().trim();
        if (designation == null) {
            erreurs.put("designation", "Indiquez ce qui est commandé.");
        } else if (designation.length() > 120) {
            erreurs.put("designation", "120 caractères au maximum.");
        }
        if (requete.quantite() == null || requete.quantite() < 1 || requete.quantite() > 100_000) {
            erreurs.put("quantite", "La quantité est comprise entre 1 et 100 000.");
        }
        LocalDate aujourdhui = LocalDate.now(horloge);
        if (requete.dateLivraisonPrevue() != null && requete.dateLivraisonPrevue().isBefore(aujourdhui)) {
            erreurs.put("dateLivraisonPrevue", "La livraison prévue ne peut pas être dans le passé.");
        }
        if (!erreurs.isEmpty()) {
            throw new ErreurMetierException(HttpStatus.BAD_REQUEST, "DONNEES_INVALIDES", erreurs.values().iterator().next(), erreurs);
        }
        Approvisionnement commande = new Approvisionnement();
        commande.setNumero(compteurService.prochainCode("APPROVISIONNEMENT", "AP-%04d"));
        if (materiel != null) {
            commande.setMaterielId(materiel.getId());
            commande.setCodeMateriel(materiel.getCode());
        }
        commande.setDesignation(designation);
        commande.setQuantite(requete.quantite());
        commande.setFournisseur(requete.fournisseur() == null || requete.fournisseur().isBlank() ? null : requete.fournisseur().trim());
        commande.setStatut(Boolean.TRUE.equals(requete.dejaCommandee()) ? StatutApprovisionnement.COMMANDEE : StatutApprovisionnement.A_COMMANDER);
        commande.setDateDemande(aujourdhui);
        commande.setDateLivraisonPrevue(requete.dateLivraisonPrevue());
        commande.setAuteurId(auteur.getId());
        commande.setNomAuteur(auteur.getNomComplet());
        commande.setDateModification(horloge.instant());
        return CommandeReponse.depuis(repository.save(commande));
    }

    public CommandeReponse commander(String id, LocalDate dateLivraisonPrevue) {
        Approvisionnement commande = commande(id);
        exiger(commande, StatutApprovisionnement.A_COMMANDER, "Seule une commande « à commander » peut être passée.");
        if (dateLivraisonPrevue != null && dateLivraisonPrevue.isBefore(LocalDate.now(horloge))) {
            throw erreurChamp("dateLivraisonPrevue", "La livraison prévue ne peut pas être dans le passé.");
        }
        commande.setStatut(StatutApprovisionnement.COMMANDEE);
        if (dateLivraisonPrevue != null) {
            commande.setDateLivraisonPrevue(dateLivraisonPrevue);
        }
        commande.setDateModification(horloge.instant());
        return CommandeReponse.depuis(repository.save(commande));
    }

    /** Commande reçue : sa quantité s'ajoute au stock du matériel. */
    public CommandeReponse recevoir(String id) {
        Approvisionnement commande = commande(id);
        if (commande.getStatut() != StatutApprovisionnement.COMMANDEE && commande.getStatut() != StatutApprovisionnement.A_COMMANDER) {
            throw new ErreurMetierException(HttpStatus.CONFLICT, "COMMANDE_CLOSE",
                    "La commande " + commande.getNumero() + " est déjà " + commande.getStatut().getLibelle().toLowerCase() + ".");
        }
        commande.setStatut(StatutApprovisionnement.RECUE);
        commande.setDateReception(LocalDate.now(horloge));
        commande.setDateModification(horloge.instant());
        Approvisionnement enregistree = repository.save(commande);
        if (enregistree.getMaterielId() != null) {
            ressourceRepository.findById(enregistree.getMaterielId()).ifPresent(materiel -> {
                materiel.setQuantite((materiel.getQuantite() == null ? 0 : materiel.getQuantite()) + enregistree.getQuantite());
                ressourceRepository.save(materiel);
            });
        }
        return CommandeReponse.depuis(enregistree);
    }

    public CommandeReponse annuler(String id) {
        Approvisionnement commande = commande(id);
        if (commande.getStatut() == StatutApprovisionnement.RECUE || commande.getStatut() == StatutApprovisionnement.ANNULEE) {
            throw new ErreurMetierException(HttpStatus.CONFLICT, "COMMANDE_CLOSE",
                    "La commande " + commande.getNumero() + " est déjà " + commande.getStatut().getLibelle().toLowerCase() + ".");
        }
        commande.setStatut(StatutApprovisionnement.ANNULEE);
        commande.setDateModification(horloge.instant());
        return CommandeReponse.depuis(repository.save(commande));
    }

    private Approvisionnement commande(String id) {
        return repository.findById(id).orElseThrow(() ->
                new ErreurMetierException(HttpStatus.NOT_FOUND, "COMMANDE_INTROUVABLE", "Cette commande n'existe pas."));
    }

    private Ressource materiel(String id) {
        return ressourceRepository.findById(id).filter(ressource -> ressource.getType() == TypeRessource.MATERIEL)
                .orElseThrow(() -> new ErreurMetierException(HttpStatus.NOT_FOUND, "MATERIEL_INTROUVABLE", "Ce matériel n'existe pas."));
    }

    private static void exiger(Approvisionnement commande, StatutApprovisionnement attendu, String message) {
        if (commande.getStatut() != attendu) {
            throw new ErreurMetierException(HttpStatus.CONFLICT, "COMMANDE_NON_MODIFIABLE", message);
        }
    }

    private static ErreurMetierException erreurChamp(String champ, String message) {
        return new ErreurMetierException(HttpStatus.BAD_REQUEST, "DONNEES_INVALIDES", message, Map.of(champ, message));
    }
}
