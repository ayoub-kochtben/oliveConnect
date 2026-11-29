package tn.oliveconnect.importation;

/**
 * Résultat d'un import.
 * Choix retenu : les lignes valides d'un fichier sont gardées même si d'autres sont refusées (« partiel ») ;
 * un fichier illisible ou aux entêtes inattendus est refusé en entier et rien n'est enregistré.
 */
public enum ResultatImport {
    REUSSI("Réussi"),
    PARTIEL("Partiel"),
    FICHIER_REFUSE("Fichier refusé"),
    AUCUN_FICHIER("Aucun fichier");

    private final String libelle;

    ResultatImport(String libelle) {
        this.libelle = libelle;
    }

    public String getLibelle() {
        return libelle;
    }
}
