package tn.oliveconnect.importation;

import java.util.ArrayList;
import java.util.List;

/**
 * Résultat du contrôle de conformité d'un fichier, avant tout enregistrement.
 *
 * @param lignes             lignes acceptées, prêtes à être enregistrées
 * @param refus              lignes refusées, avec la raison
 * @param lignesLues         nombre de lignes de données lues (sans l'entête)
 * @param raisonRefusFichier raison du refus du fichier entier, ou null si le fichier est lisible
 */
public record Analyse<T>(List<T> lignes, List<ImportDonnees.LigneRefusee> refus, int lignesLues, String raisonRefusFichier) {

    public static <T> Analyse<T> fichierRefuse(String raison) {
        return new Analyse<>(List.of(), List.of(), 0, raison);
    }

    public boolean fichierAccepte() {
        return raisonRefusFichier == null;
    }

    /** Petit outil de construction : ajoute les lignes et les refus au fil de la lecture. */
    public static final class Construction<T> {
        private final List<T> lignes = new ArrayList<>();
        private final List<ImportDonnees.LigneRefusee> refus = new ArrayList<>();
        private int lues;

        public void lue() {
            lues++;
        }

        public void accepter(T ligne) {
            lignes.add(ligne);
        }

        public void refuser(int numero, String champ, String valeur, String raison) {
            refus.add(new ImportDonnees.LigneRefusee(numero, champ, valeur == null ? "" : valeur, raison));
        }

        public Analyse<T> terminer() {
            return new Analyse<>(lignes, refus, lues, null);
        }
    }
}
