package tn.oliveconnect.importation;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import tn.oliveconnect.utilisateur.Delegation;

/**
 * Import des relevés du service météo (fichier meteo_AAAAMMJJ.csv).
 * Colonnes : delegation;date;heure;temperature;pluieMm;humidite;ventKmh — délégation écrite comme dans l'application
 * (SAKIET_EZZIT…), date jj/mm/aaaa, heure hh:mm.
 * Contrôles : délégation connue, date pas dans le futur, température de -10 à 55 °C, pluie de 0 à 300 mm, humidité de
 * 0 à 100 %, vent de 0 à 200 km/h. Effets : relevés ajoutés à la série temporelle ; les fortes pluies sont signalées.
 */
@Component
@RequiredArgsConstructor
public class ImportMeteo implements TraitementImport<ImportMeteo.Ligne> {

    static final List<String> COLONNES = List.of("delegation", "date", "heure", "temperature", "pluieMm", "humidite", "ventKmh");

    /** Au-delà, la pluie est signalée dans les effets de l'import (accès boueux, récolte à décaler). */
    static final double FORTE_PLUIE_MM = 20;

    record Ligne(Delegation delegation, Instant date, double temperature, double pluieMm, int humidite, double ventKmh) {
    }

    private final MongoTemplate mongoTemplate;
    private final Clock horloge;

    @Override
    public SourceImport source() {
        return SourceImport.METEO;
    }

    @Override
    public Analyse<Ligne> analyser(String nomFichier, byte[] contenu) {
        LecteurFichiers.Csv csv = LecteurFichiers.lireCsv(contenu, COLONNES);
        if (csv.raisonRefus() != null) {
            return Analyse.fichierRefuse(csv.raisonRefus());
        }
        Instant maintenant = horloge.instant();
        Set<String> dejaVus = new HashSet<>();
        Analyse.Construction<Ligne> analyse = new Analyse.Construction<>();
        for (int rang = 0; rang < csv.lignes().size(); rang++) {
            String[] cellules = csv.lignes().get(rang);
            int numero = rang + 2;
            if (cellules == null) {
                continue;
            }
            analyse.lue();
            if (cellules.length != COLONNES.size()) {
                analyse.refuser(numero, "—", cellules.length + " colonnes", COLONNES.size() + " colonnes attendues");
                continue;
            }
            Delegation delegation = delegation(cellules[0]);
            LocalDate jour = LecteurFichiers.date(cellules[1]);
            LocalTime heure = LecteurFichiers.heure(cellules[2]);
            Double temperature = LecteurFichiers.decimal(cellules[3]);
            Double pluie = LecteurFichiers.decimal(cellules[4]);
            Integer humidite = LecteurFichiers.entier(cellules[5]);
            Double vent = LecteurFichiers.decimal(cellules[6]);
            if (delegation == null) {
                analyse.refuser(numero, "delegation", cellules[0], "Délégation inconnue");
            } else if (jour == null || heure == null) {
                analyse.refuser(numero, "date", cellules[1] + " " + cellules[2], "Date ou heure invalide (jj/mm/aaaa hh:mm)");
            } else if (temperature == null || temperature < -10 || temperature > 55) {
                analyse.refuser(numero, "temperature", cellules[3], "Doit être entre -10 et 55 °C");
            } else if (pluie == null || pluie < 0 || pluie > 300) {
                analyse.refuser(numero, "pluieMm", cellules[4], "Doit être entre 0 et 300 mm");
            } else if (humidite == null || humidite < 0 || humidite > 100) {
                analyse.refuser(numero, "humidite", cellules[5], "Doit être un entier entre 0 et 100 %");
            } else if (vent == null || vent < 0 || vent > 200) {
                analyse.refuser(numero, "ventKmh", cellules[6], "Doit être entre 0 et 200 km/h");
            } else {
                Instant date = jour.atTime(heure).atZone(horloge.getZone()).toInstant();
                if (date.isAfter(maintenant)) {
                    analyse.refuser(numero, "date", cellules[1] + " " + cellules[2], "Date dans le futur");
                } else if (!dejaVus.add(delegation + "|" + date)) {
                    analyse.refuser(numero, "delegation", cellules[0], "Relevé en double dans le fichier");
                } else {
                    analyse.accepter(new Ligne(delegation, date, temperature, pluie, humidite, vent));
                }
            }
        }
        return analyse.terminer();
    }

    @Override
    public List<String> enregistrer(String nomFichier, List<Ligne> lignes, String numeroImport) {
        mongoTemplate.insertAll(lignes.stream().map(ligne -> {
            ReleveMeteo releve = new ReleveMeteo();
            releve.setDate(ligne.date());
            releve.setDelegation(ligne.delegation());
            releve.setTemperature(ligne.temperature());
            releve.setPluieMm(ligne.pluieMm());
            releve.setHumidite(ligne.humidite());
            releve.setVentKmh(ligne.ventKmh());
            releve.setNumeroImport(numeroImport);
            return releve;
        }).toList());
        List<String> effets = new ArrayList<>();
        effets.add(lignes.size() + " relevé(s) météo ajouté(s)");
        List<String> pluvieuses = lignes.stream().filter(ligne -> ligne.pluieMm() >= FORTE_PLUIE_MM)
                .map(ligne -> ligne.delegation().getLibelle()).distinct().toList();
        if (!pluvieuses.isEmpty()) {
            effets.add("Fortes pluies (≥ " + (int) FORTE_PLUIE_MM + " mm) : " + String.join(", ", pluvieuses));
        }
        return effets;
    }

    static Delegation delegation(String valeur) {
        if (valeur == null || valeur.isBlank()) {
            return null;
        }
        String recherche = valeur.trim();
        for (Delegation delegation : Delegation.values()) {
            if (delegation.name().equalsIgnoreCase(recherche) || delegation.getLibelle().equalsIgnoreCase(recherche)) {
                return delegation;
            }
        }
        return null;
    }
}
