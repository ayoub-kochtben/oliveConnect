package tn.oliveconnect.configuration;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Réglages propres à OliveConnect, lus dans application.yml (préfixe "oliveconnect").
 * Les valeurs sensibles (secret, mot de passe) viennent des variables d'environnement en production.
 */
@ConfigurationProperties(prefix = "oliveconnect")
public record OliveConnectProperties(
        Securite securite,
        PremierAdministrateur premierAdministrateur,
        Sauvegarde sauvegarde,
        Supervision supervision,
        TempsReel tempsReel,
        Photos photos,
        Imports imports) {

    /**
     * Réglages de la connexion.
     * La durée de session, les tentatives et la durée de blocage ne sont que les valeurs du premier démarrage :
     * l'administrateur les modifie ensuite dans les paramètres.
     */
    public record Securite(
            String secretJeton,
            Duration dureeJeton,
            int tentativesAvantBlocage,
            Duration dureeBlocage) {
    }

    /** Compte administrateur créé automatiquement au premier démarrage. */
    public record PremierAdministrateur(
            String nom,
            String prenom,
            String email,
            String telephone,
            String motDePasse) {
    }

    /**
     * Sauvegardes de la base avec l'outil mongodump.
     *
     * @param dossier         dossier où sont rangées les sauvegardes
     * @param outilMongodump  chemin de l'outil mongodump
     * @param conservation    nombre de sauvegardes gardées (les plus anciennes sont supprimées)
     * @param planification   moment de la sauvegarde automatique (expression cron)
     */
    public record Sauvegarde(String dossier, String outilMongodump, int conservation, String planification) {
    }

    /** @param adresseGrafana adresse du tableau Grafana (vide tant que Grafana n'est pas installé) */
    public record Supervision(String adresseGrafana) {
    }

    /** @param originesAutorisees adresses des pages autorisées à ouvrir la connexion temps réel (séparées par des virgules) */
    public record TempsReel(String originesAutorisees) {
    }

    /**
     * Photos jointes aux signalements (décision 15), rangées en fichiers sur le serveur.
     *
     * @param dossier       dossier des photos (inclus dans les sauvegardes)
     * @param tailleMaximum taille maximale d'une photo, en octets
     */
    public record Photos(String dossier, long tailleMaximum) {
    }

    /**
     * Imports automatiques des données externes simulées (fichiers JSON / CSV).
     *
     * @param dossier dossier qui contient un sous-dossier par source (referentiels, meteo, maturite, pressoirs) ;
     *                un fichier traité est déplacé dans le sous-dossier « archive » de sa source
     * @param planificationActive faux pour arrêter les imports automatiques (tests) ; le lancement à la main reste possible
     */
    public record Imports(String dossier, boolean planificationActive) {
    }
}
