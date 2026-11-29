package tn.oliveconnect.tournee;

import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.PersistenceCreator;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tn.oliveconnect.demande.TypeRecolte;
import tn.oliveconnect.ressource.TypeRessource;
import tn.oliveconnect.verger.StatutRecolte;

/**
 * Tournée de collecte : un jour, un chef d'équipe, un pressoir de destination, les vergers à récolter (étapes)
 * et les ressources affectées (tracteurs, bennes, ouvriers, matériel).
 * Collection MongoDB : « tournees ».
 * - Étapes et affectations sont rangées dans la tournée (sous-documents) : elles sont toujours lues avec elle.
 * - Les noms (chef, pressoir, verger, agriculteur, ressource) sont copiés pour l'affichage sans relire les autres collections.
 * - Ce qui se passe sur le terrain est aussi rangé dans la tournée : contrôle des ressources au départ, ouvriers présents,
 *   problèmes signalés par le chef d'équipe, remplacements faits par la logistique.
 * - Index : (date, statut) pour la liste du jour ; (ressource, date) pour vérifier qu'une ressource n'est prise
 *   qu'une fois par jour ; (chef, date) pour la même règle sur les chefs d'équipe et pour « mes tournées ».
 * - Le numéro de version empêche deux personnes d'écraser mutuellement leurs modifications.
 */
@Document(collection = "tournees")
@CompoundIndexes({
        @CompoundIndex(name = "date_statut", def = "{'date': 1, 'statut': 1}"),
        @CompoundIndex(name = "ressource_date", def = "{'affectations.ressourceId': 1, 'date': 1}"),
        @CompoundIndex(name = "chef_date", def = "{'chefEquipeId': 1, 'date': -1}")
})
@Getter
@Setter
@NoArgsConstructor
public class Tournee {

    @Id
    private String id;

    @Version
    private Long version;

    /** Numéro lisible (T-0001…). */
    @Indexed(unique = true)
    private String numero;

    private LocalDate date;
    private StatutTournee statut;

    private String chefEquipeId;
    private String nomChefEquipe;

    private String pressoirId;
    private String nomPressoir;

    private List<Etape> etapes = new ArrayList<>();
    private List<Affectation> affectations = new ArrayList<>();

    /** Consigne laissée au chef d'équipe (accès, horaires…). */
    private String commentaire;
    private String motifAnnulation;

    private String createurId;
    private Instant dateCreation;

    /** Départ et livraison, posés par le chef d'équipe. */
    private Instant dateDepart;
    private Instant dateLivraison;
    private String commentaireDepart;

    /** Ressources cochées présentes ou absentes au départ. */
    private List<ControleDepart> controlesDepart = new ArrayList<>();

    /** Ouvriers présents au départ, par équipe. */
    private List<PresenceEquipe> presences = new ArrayList<>();

    /** Problèmes signalés sur le terrain (panne, ressource absente, accès impossible…). */
    private List<Probleme> problemes = new ArrayList<>();

    /** Ressources remplacées par le responsable logistique (panne, absence). */
    private List<Remplacement> remplacements = new ArrayList<>();

    private List<ChangementStatut> historique = new ArrayList<>();

    /**
     * Un verger à récolter pendant la tournée, dans l'ordre de passage, et ce que le chef d'équipe en a saisi.
     * Les champs de saisie sont vides tant que la récolte du verger n'a pas commencé.
     */
    public record Etape(int ordre, String demandeId, String numeroDemande, String vergerId, String nomVerger,
            String agriculteurId, String nomAgriculteur, TypeRecolte type, int quantiteEstimeeKg,
            Integer quantiteRecolteeKg, Integer avancementPourcent, StatutRecolte statutVerger, Boolean retiree,
            String motifRetrait, Instant derniereNotification) {

        /** Constructeur utilisé pour lire les documents MongoDB (anciens documents : champs de saisie absents). */
        @PersistenceCreator
        public Etape {
        }

        /** Étape d'une tournée qui vient d'être planifiée : rien n'est encore saisi. */
        public Etape(int ordre, String demandeId, String numeroDemande, String vergerId, String nomVerger,
                String agriculteurId, String nomAgriculteur, TypeRecolte type, int quantiteEstimeeKg) {
            this(ordre, demandeId, numeroDemande, vergerId, nomVerger, agriculteurId, nomAgriculteur, type, quantiteEstimeeKg,
                    null, null, null, false, null, null);
        }

        public Etape avecQuantite(int quantite) {
            return new Etape(ordre, demandeId, numeroDemande, vergerId, nomVerger, agriculteurId, nomAgriculteur, type, quantite,
                    quantiteRecolteeKg, avancementPourcent, statutVerger, retiree, motifRetrait, derniereNotification);
        }

        public Etape avecOrdre(int nouvelOrdre) {
            return new Etape(nouvelOrdre, demandeId, numeroDemande, vergerId, nomVerger, agriculteurId, nomAgriculteur, type,
                    quantiteEstimeeKg, quantiteRecolteeKg, avancementPourcent, statutVerger, retiree, motifRetrait,
                    derniereNotification);
        }

        /** Nouvelle saisie du chef d'équipe sur le terrain. */
        public Etape avecSaisie(int quantite, int avancement, StatutRecolte etatDuVerger, Instant notification) {
            return new Etape(ordre, demandeId, numeroDemande, vergerId, nomVerger, agriculteurId, nomAgriculteur, type,
                    quantiteEstimeeKg, quantite, avancement, etatDuVerger, retiree, motifRetrait, notification);
        }

        /** Verger retiré de la tournée pendant la récolte (verger pas mûr, accès impossible…). */
        public Etape retirer(String motif) {
            return new Etape(ordre, demandeId, numeroDemande, vergerId, nomVerger, agriculteurId, nomAgriculteur, type,
                    quantiteEstimeeKg, quantiteRecolteeKg, avancementPourcent, statutVerger, true, motif, derniereNotification);
        }

        public boolean estRetiree() {
            return Boolean.TRUE.equals(retiree);
        }

        public boolean estRecoltee() {
            return statutVerger == StatutRecolte.RECOLTE;
        }

        /** Quantité qui sert à répartir le poids d'une benne : la quantité récoltée si elle est saisie, sinon l'estimée. */
        public int quantitePourRepartition() {
            return quantiteRecolteeKg != null ? quantiteRecolteeKg : quantiteEstimeeKg;
        }
    }

    /** Une ressource affectée à la tournée ; la capacité n'est remplie que pour une benne. */
    public record Affectation(String ressourceId, TypeRessource type, String code, String nom, Integer capaciteKg,
            String nomEquipe) {
    }

    /** Une ressource contrôlée au départ : présente ou absente. */
    public record ControleDepart(String ressourceId, String code, TypeRessource type, boolean present, String commentaire) {
    }

    /** Ouvriers d'une équipe présents au départ (« 7 sur 8 »). */
    public record PresenceEquipe(String nomEquipe, int prevus, int presents) {
    }

    /**
     * Un problème signalé sur le terrain par le chef d'équipe.
     * « Traité » quand le responsable logistique l'a pris en compte (panne confirmée, ressource remplacée…).
     */
    public record Probleme(String identifiant, TypeProbleme type, String ressourceId, String codeRessource, String vergerId,
            String nomVerger, String description, Instant date, String auteurId, String nomAuteur, boolean traite,
            Instant dateTraitement, String nomTraitePar, String reponse) {

        public Probleme traiter(Instant quand, String parQui, String texte) {
            return new Probleme(identifiant, type, ressourceId, codeRessource, vergerId, nomVerger, description, date, auteurId,
                    nomAuteur, true, quand, parQui, texte);
        }
    }

    /** Une ressource remplacée par une autre (règle : le responsable logistique peut remplacer une ressource). */
    public record Remplacement(String ancienneRessourceId, String ancienCode, String nouvelleRessourceId, String nouveauCode,
            TypeRessource type, String motif, Instant date, String auteurId, String nomAuteur) {
    }

    /** Un changement d'état, gardé à vie dans la tournée. */
    public record ChangementStatut(StatutTournee ancien, StatutTournee nouveau, Instant date, String auteurId,
            String commentaire) {
    }

    public void changerStatut(StatutTournee nouveau, Instant date, String auteurId, String commentaire) {
        historique.add(new ChangementStatut(statut, nouveau, date, auteurId, commentaire));
        statut = nouveau;
    }

    /** Étapes encore à récolter (les vergers retirés pendant la récolte ne comptent plus). */
    public List<Etape> etapesActives() {
        return etapes.stream().filter(etape -> !etape.estRetiree()).toList();
    }

    public int quantiteEstimeeKg() {
        return etapesActives().stream().mapToInt(Etape::quantiteEstimeeKg).sum();
    }

    /** Somme des quantités saisies par le chef d'équipe (0 tant que rien n'est saisi). */
    public int quantiteRecolteeKg() {
        return etapesActives().stream().mapToInt(etape -> etape.quantiteRecolteeKg() == null ? 0 : etape.quantiteRecolteeKg()).sum();
    }

    /** Avancement moyen des vergers de la tournée, en pourcentage. */
    public int avancementPourcent() {
        List<Etape> actives = etapesActives();
        if (actives.isEmpty()) {
            return 0;
        }
        return (int) Math.round(actives.stream()
                .mapToInt(etape -> etape.avancementPourcent() == null ? 0 : etape.avancementPourcent()).average().orElse(0));
    }

    public int capaciteBennesKg() {
        return affectations.stream().filter(affectation -> affectation.type() == TypeRessource.BENNE)
                .mapToInt(affectation -> affectation.capaciteKg() == null ? 0 : affectation.capaciteKg()).sum();
    }
}
