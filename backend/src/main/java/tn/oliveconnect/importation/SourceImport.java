package tn.oliveconnect.importation;

import java.util.List;

import tn.oliveconnect.parametres.FrequenceImport;
import tn.oliveconnect.parametres.Parametres;

/**
 * Sources externes simulées (acteurs secondaires) : un sous-dossier de fichiers par source.
 * Les fréquences sont celles des paramètres (section « Imports »).
 */
public enum SourceImport {
    REFERENTIELS("Référentiels", "referentiels", "Référentiel de la coopérative",
            List.of("varietes*.json", "pressoirs*.json", "ressources*.json", "vergers*.json")),
    METEO("Météo", "meteo", "Service météo", List.of("meteo_AAAAMMJJ.csv")),
    MATURITE("Maturité", "maturite", "Capteurs de maturité", List.of("maturite_AAAAMMJJ.csv")),
    CAPACITE_PRESSOIRS("Capacité des pressoirs", "pressoirs", "Système du pressoir", List.of("capacite*.json"));

    private final String libelle;
    private final String dossier;
    private final String systeme;
    private final List<String> fichiersAttendus;

    SourceImport(String libelle, String dossier, String systeme, List<String> fichiersAttendus) {
        this.libelle = libelle;
        this.dossier = dossier;
        this.systeme = systeme;
        this.fichiersAttendus = fichiersAttendus;
    }

    public String getLibelle() {
        return libelle;
    }

    /** Sous-dossier des fichiers de cette source. */
    public String getDossier() {
        return dossier;
    }

    /** Système externe qui fournit les fichiers. */
    public String getSysteme() {
        return systeme;
    }

    public List<String> getFichiersAttendus() {
        return fichiersAttendus;
    }

    /** Vrai si ce nom de fichier appartient à cette source (le dossier « pressoirs » contient aussi le référentiel). */
    public boolean accepte(String nomFichier) {
        String nom = nomFichier.toLowerCase();
        return switch (this) {
            case REFERENTIELS -> nom.endsWith(".json") && (nom.startsWith("varietes") || nom.startsWith("pressoirs")
                    || nom.startsWith("ressources") || nom.startsWith("vergers"));
            case METEO -> nom.startsWith("meteo") && nom.endsWith(".csv");
            case MATURITE -> nom.startsWith("maturite") && nom.endsWith(".csv");
            case CAPACITE_PRESSOIRS -> nom.startsWith("capacite") && nom.endsWith(".json");
        };
    }

    /** Fréquence réglée dans les paramètres pour cette source. */
    public FrequenceImport frequence(Parametres.Imports reglages) {
        return switch (this) {
            case REFERENTIELS -> reglages.referentiels();
            case METEO, MATURITE -> reglages.meteoEtMaturite();
            case CAPACITE_PRESSOIRS -> reglages.capacitePressoirs();
        };
    }
}
