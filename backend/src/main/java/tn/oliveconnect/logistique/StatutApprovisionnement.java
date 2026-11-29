package tn.oliveconnect.logistique;

/** Avancement d'une commande : à commander → commandée → reçue, ou annulée. */
public enum StatutApprovisionnement {
    A_COMMANDER("À commander"),
    COMMANDEE("Commandée"),
    RECUE("Reçue"),
    ANNULEE("Annulée");

    private final String libelle;

    StatutApprovisionnement(String libelle) {
        this.libelle = libelle;
    }

    public String getLibelle() {
        return libelle;
    }
}
