package tn.oliveconnect.importation;

import java.util.List;

/**
 * Traitement d'une source : contrôle de conformité d'un fichier (sans rien écrire), puis enregistrement des lignes
 * acceptées. Chaque source a son implémentation (maturité, météo, capacité des pressoirs, référentiels).
 */
public interface TraitementImport<T> {

    SourceImport source();

    /** Lit le fichier et contrôle chaque ligne. N'écrit rien en base. */
    Analyse<T> analyser(String nomFichier, byte[] contenu);

    /** Enregistre les lignes acceptées et renvoie les effets, en phrases courtes. */
    List<String> enregistrer(String nomFichier, List<T> lignes, String numeroImport);
}
