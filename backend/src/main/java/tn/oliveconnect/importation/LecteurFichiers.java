package tn.oliveconnect.importation;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Lecture des fichiers externes : CSV (séparateur « ; », UTF-8, marque d'ordre acceptée) et JSON (tableau d'objets).
 * Les erreurs de lecture deviennent des raisons lisibles, jamais des exceptions techniques.
 */
final class LecteurFichiers {

    static final DateTimeFormatter FORMAT_DATE = DateTimeFormatter.ofPattern("dd/MM/uuuu").withResolverStyle(ResolverStyle.STRICT);
    static final DateTimeFormatter FORMAT_HEURE = DateTimeFormatter.ofPattern("HH:mm");
    private static final JsonMapper JSON = JsonMapper.builder().build();

    private LecteurFichiers() {
    }

    /** Un fichier CSV : ses lignes de données (cellules), numérotées comme dans le fichier (l'entête est la ligne 1). */
    record Csv(List<String[]> lignes, String raisonRefus) {
    }

    /** Lit un CSV et vérifie que l'entête correspond exactement aux colonnes attendues. */
    static Csv lireCsv(byte[] contenu, List<String> colonnes) {
        String texte = new String(contenu, StandardCharsets.UTF_8);
        if (texte.startsWith("﻿")) {
            texte = texte.substring(1);
        }
        List<String> brutes = texte.lines().toList();
        if (brutes.isEmpty() || brutes.getFirst().isBlank()) {
            return new Csv(List.of(), "Fichier vide.");
        }
        List<String> entete = Arrays.stream(brutes.getFirst().split(";", -1)).map(String::trim).toList();
        if (!entete.equals(colonnes)) {
            return new Csv(List.of(), "Entête inattendue : « " + String.join(";", entete) + " » au lieu de « "
                    + String.join(";", colonnes) + " ».");
        }
        List<String[]> lignes = new ArrayList<>();
        for (int rang = 1; rang < brutes.size(); rang++) {
            lignes.add(brutes.get(rang).isBlank() ? null : brutes.get(rang).split(";", -1));
        }
        return new Csv(lignes, null);
    }

    /** Un fichier JSON : ses objets, dans l'ordre. */
    record Json(List<JsonNode> objets, String raisonRefus) {
    }

    static Json lireJson(byte[] contenu) {
        try {
            JsonNode racine = JSON.readTree(contenu);
            if (racine == null || !racine.isArray()) {
                return new Json(List.of(), "Le fichier doit contenir un tableau JSON d'objets.");
            }
            List<JsonNode> objets = new ArrayList<>();
            racine.forEach(objets::add);
            return new Json(objets, null);
        } catch (RuntimeException erreur) {
            return new Json(List.of(), "JSON illisible : vérifiez les guillemets, virgules et crochets.");
        }
    }

    // --- Conversions contrôlées : null si la valeur est invalide ---

    static LocalDate date(String valeur) {
        try {
            return LocalDate.parse(valeur.trim(), FORMAT_DATE);
        } catch (DateTimeParseException | NullPointerException erreur) {
            try {
                return LocalDate.parse(valeur.trim());
            } catch (DateTimeParseException | NullPointerException autre) {
                return null;
            }
        }
    }

    static LocalTime heure(String valeur) {
        try {
            return LocalTime.parse(valeur.trim(), FORMAT_HEURE);
        } catch (DateTimeParseException | NullPointerException erreur) {
            return null;
        }
    }

    static Integer entier(String valeur) {
        try {
            return Integer.valueOf(valeur.trim());
        } catch (NumberFormatException | NullPointerException erreur) {
            return null;
        }
    }

    static Double decimal(String valeur) {
        try {
            return Double.valueOf(valeur.trim().replace(',', '.'));
        } catch (NumberFormatException | NullPointerException erreur) {
            return null;
        }
    }

    /** Texte d'un champ JSON, ou null s'il est absent ou vide. */
    static String texte(JsonNode objet, String champ) {
        JsonNode valeur = objet.get(champ);
        if (valeur == null || valeur.isNull()) {
            return null;
        }
        String texte = valeur.isValueNode() ? valeur.asString() : valeur.toString();
        return texte == null || texte.isBlank() ? null : texte.trim();
    }

    static String majuscules(String texte) {
        return texte == null ? null : texte.toUpperCase(Locale.ROOT);
    }
}
