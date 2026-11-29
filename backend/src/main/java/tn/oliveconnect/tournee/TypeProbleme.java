package tn.oliveconnect.tournee;

/** Problème signalé par le chef d'équipe pendant une tournée. */
public enum TypeProbleme {
    PANNE_RESSOURCE("Panne d'une ressource"),
    RESSOURCE_ABSENTE("Ressource absente"),
    ACCES_IMPOSSIBLE("Accès impossible"),
    VERGER_PAS_MUR("Verger pas mûr"),
    METEO("Météo"),
    AUTRE("Autre");

    private final String libelle;

    TypeProbleme(String libelle) {
        this.libelle = libelle;
    }

    public String getLibelle() {
        return libelle;
    }

    /** Problème qui concerne une ressource : la logistique doit intervenir. */
    public boolean concerneUneRessource() {
        return this == PANNE_RESSOURCE || this == RESSOURCE_ABSENTE;
    }
}
