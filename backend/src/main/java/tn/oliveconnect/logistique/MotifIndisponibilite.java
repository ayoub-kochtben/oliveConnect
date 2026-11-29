package tn.oliveconnect.logistique;

/** Raison pour laquelle une ressource est indisponible pendant une période. */
public enum MotifIndisponibilite {
    PANNE("Panne"),
    REVISION("Révision"),
    CONGE("Congé"),
    AUTRE("Autre");

    private final String libelle;

    MotifIndisponibilite(String libelle) {
        this.libelle = libelle;
    }

    public String getLibelle() {
        return libelle;
    }
}
