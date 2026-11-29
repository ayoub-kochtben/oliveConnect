package tn.oliveconnect.importation;

import static org.springframework.data.mongodb.core.query.Criteria.where;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import tn.oliveconnect.alerte.Alerte;
import tn.oliveconnect.alerte.AlerteRepository;
import tn.oliveconnect.alerte.StatutAlerte;
import tn.oliveconnect.alerte.TypeAlerte;
import tn.oliveconnect.compteur.CompteurService;
import tn.oliveconnect.notification.CategorieNotification;
import tn.oliveconnect.notification.NotificationService;
import tn.oliveconnect.notification.NouvelleNotification;
import tn.oliveconnect.parametres.ParametresService;
import tn.oliveconnect.utilisateur.Role;
import tn.oliveconnect.verger.StatutRecolte;
import tn.oliveconnect.verger.Verger;
import tn.oliveconnect.verger.VergerRepository;

/**
 * Import des relevés des capteurs de maturité (fichier maturite_AAAAMMJJ.csv).
 * Colonnes : codeVerger;date;heure;indice;capteur — date jj/mm/aaaa, heure hh:mm, indice de 0 à 100.
 * Contrôles : verger connu et non archivé, date valide et pas dans le futur, indice entre 0 et 100, pas deux relevés du
 * même verger à la même heure dans le fichier.
 * Effets : relevés ajoutés à la série temporelle ; maturité du verger = son relevé le plus récent (« mûr » au-delà du
 * seuil des paramètres) ; une alerte de maturité automatique par verger au-delà du seuil, seulement si aucune alerte
 * n'est déjà ouverte ou prise en charge pour ce verger (pas de doublon toutes les 15 minutes).
 */
@Component
@RequiredArgsConstructor
public class ImportMaturite implements TraitementImport<ImportMaturite.Ligne> {

    static final List<String> COLONNES = List.of("codeVerger", "date", "heure", "indice", "capteur");

    record Ligne(Verger verger, Instant date, int indice, String capteur) {
    }

    private final MongoTemplate mongoTemplate;
    private final VergerRepository vergerRepository;
    private final AlerteRepository alerteRepository;
    private final ParametresService parametresService;
    private final CompteurService compteurService;
    private final NotificationService notificationService;
    private final Clock horloge;

    @Override
    public SourceImport source() {
        return SourceImport.MATURITE;
    }

    @Override
    public Analyse<Ligne> analyser(String nomFichier, byte[] contenu) {
        LecteurFichiers.Csv csv = LecteurFichiers.lireCsv(contenu, COLONNES);
        if (csv.raisonRefus() != null) {
            return Analyse.fichierRefuse(csv.raisonRefus());
        }
        Set<String> codes = csv.lignes().stream().filter(cellules -> cellules != null && cellules.length > 0)
                .map(cellules -> cellules[0].trim()).collect(Collectors.toSet());
        Map<String, Verger> vergers = mongoTemplate.find(Query.query(where("code").in(codes).and("archive").is(false)), Verger.class)
                .stream().collect(Collectors.toMap(Verger::getCode, Function.identity()));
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
            Verger verger = vergers.get(cellules[0].trim());
            LocalDate jour = LecteurFichiers.date(cellules[1]);
            LocalTime heure = LecteurFichiers.heure(cellules[2]);
            Integer indice = LecteurFichiers.entier(cellules[3]);
            if (verger == null) {
                analyse.refuser(numero, "codeVerger", cellules[0], "Verger inconnu ou archivé");
            } else if (jour == null) {
                analyse.refuser(numero, "date", cellules[1], "Date invalide (jj/mm/aaaa)");
            } else if (heure == null) {
                analyse.refuser(numero, "heure", cellules[2], "Heure invalide (hh:mm)");
            } else if (indice == null || indice < 0 || indice > 100) {
                analyse.refuser(numero, "indice", cellules[3], "Doit être un entier entre 0 et 100");
            } else {
                Instant date = jour.atTime(heure).atZone(horloge.getZone()).toInstant();
                if (date.isAfter(maintenant)) {
                    analyse.refuser(numero, "date", cellules[1] + " " + cellules[2], "Date dans le futur");
                } else if (!dejaVus.add(verger.getCode() + "|" + date)) {
                    analyse.refuser(numero, "codeVerger", cellules[0], "Relevé en double dans le fichier");
                } else {
                    analyse.accepter(new Ligne(verger, date, indice, cellules[4].isBlank() ? null : cellules[4].trim()));
                }
            }
        }
        return analyse.terminer();
    }

    @Override
    public List<String> enregistrer(String nomFichier, List<Ligne> lignes, String numeroImport) {
        List<ReleveMaturite> releves = lignes.stream().map(ligne -> {
            ReleveMaturite releve = new ReleveMaturite();
            releve.setDate(ligne.date());
            releve.setVergerId(ligne.verger().getId());
            releve.setCodeVerger(ligne.verger().getCode());
            releve.setIndice(ligne.indice());
            releve.setCapteur(ligne.capteur());
            releve.setNumeroImport(numeroImport);
            return releve;
        }).toList();
        mongoTemplate.insertAll(releves);

        // Maturité de chaque verger = son relevé le plus récent du fichier (s'il est plus récent que la valeur actuelle)
        int seuil = parametresService.actuels().regles().seuilAlerteMaturite();
        Map<String, Ligne> dernieres = new LinkedHashMap<>();
        lignes.stream().sorted(Comparator.comparing(Ligne::date))
                .forEach(ligne -> dernieres.put(ligne.verger().getId(), ligne));
        int alertes = 0;
        List<String> vergersAlertes = new ArrayList<>();
        for (Ligne derniere : dernieres.values()) {
            Verger verger = vergerRepository.findById(derniere.verger().getId()).orElse(null);
            if (verger == null) {
                continue;
            }
            verger.setNiveauMaturite(derniere.indice());
            if (derniere.indice() >= seuil && verger.getStatutRecolte() == StatutRecolte.NON_MUR) {
                verger.setStatutRecolte(StatutRecolte.MUR);
            }
            vergerRepository.save(verger);
            if (derniere.indice() >= seuil && creerAlerteAutomatique(verger, derniere, seuil, numeroImport)) {
                alertes++;
                vergersAlertes.add(verger.getNom());
            }
        }
        List<String> effets = new ArrayList<>();
        effets.add(releves.size() + " relevé(s) de maturité ajouté(s)");
        effets.add("Maturité mise à jour sur " + dernieres.size() + " verger(s)");
        if (alertes > 0) {
            effets.add(alertes + " alerte(s) de maturité automatique(s) : " + String.join(", ", vergersAlertes));
        }
        return effets;
    }

    /** Crée l'alerte si le verger n'en a pas déjà une ouverte ou prise en charge ; renvoie vrai si elle est créée. */
    private boolean creerAlerteAutomatique(Verger verger, Ligne ligne, int seuil, String numeroImport) {
        if (!alerteRepository.findByVergerIdAndStatutIn(verger.getId(), List.of(StatutAlerte.OUVERTE, StatutAlerte.PRISE_EN_CHARGE)).isEmpty()) {
            return false;
        }
        Alerte alerte = new Alerte();
        alerte.setNumero(compteurService.prochainCode("ALERTE", "AL-%04d"));
        alerte.setAgriculteurId(verger.getAgriculteurId());
        alerte.setVergerId(verger.getId());
        alerte.setNomVerger(verger.getNom());
        alerte.setType(TypeAlerte.MATURITE);
        alerte.setPosition(verger.getLocalisation());
        alerte.setDescription("Capteur" + (ligne.capteur() == null ? "" : " " + ligne.capteur()) + " : maturité " + ligne.indice()
                + " % (seuil " + seuil + " %).");
        alerte.setStatut(StatutAlerte.OUVERTE);
        alerte.setDateCreation(horloge.instant());
        alerte.setAutomatique(true);
        alerte.setNumeroImport(numeroImport);
        Alerte enregistree = alerteRepository.save(alerte);
        notificationService.notifierRole(Role.RESPONSABLE_COLLECTE, NouvelleNotification.simple(CategorieNotification.ALERTE,
                "Maturité · " + verger.getNom(), "Alerte automatique " + enregistree.getNumero() + " : capteur à " + ligne.indice()
                        + " % (seuil " + seuil + " %).", "/collecte/alertes"));
        notificationService.notifierPersonne(verger.getAgriculteurId(), NouvelleNotification.simple(CategorieNotification.ALERTE,
                "Votre verger " + verger.getNom() + " est mûr", "Les capteurs mesurent " + ligne.indice()
                        + " % de maturité : pensez à déclarer votre récolte.", "/agriculteur/demandes/nouvelle"));
        return true;
    }
}
