package tn.oliveconnect.importation;

import static org.springframework.data.mongodb.core.query.Criteria.where;

import java.time.Instant;
import java.util.List;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.support.PageableExecutionUtils;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import tn.oliveconnect.common.PageResultat;
import tn.oliveconnect.common.exception.ErreurMetierException;
import tn.oliveconnect.parametres.ParametresService;

/**
 * Page « Imports » de l'administrateur : état de chaque source (dernier import, prochain passage, fichiers en attente,
 * format attendu) et journal des imports filtré et paginé.
 */
@Service
@RequiredArgsConstructor
public class AdministrationImportsService {

    /** Une colonne (ou un champ JSON) attendue, avec sa règle de contrôle. */
    public record Colonne(String nom, String type, String regle) {
    }

    public record EtatSource(SourceImport source, String libelle, String systeme, String dossier, List<String> fichiersAttendus,
            String libelleFrequence, Instant prochainPassage, int fichiersEnAttente, ImportReponse dernier, List<Colonne> format) {
    }

    /** Une ligne du journal, avec le libellé de son résultat. */
    public record ImportReponse(String id, String numero, SourceImport source, String libelleSource, String fichier, Instant debut,
            long dureeMillisecondes, ResultatImport resultat, String libelleResultat, int lignesLues, int lignesAcceptees,
            int lignesRefusees, String raisonRefusFichier, List<ImportDonnees.LigneRefusee> refus, List<String> effets, String lancePar,
            String archive) {

        public static ImportReponse depuis(ImportDonnees trace) {
            return new ImportReponse(trace.getId(), trace.getNumero(), trace.getSource(), trace.getSource().getLibelle(), trace.getFichier(),
                    trace.getDebut(), trace.getDureeMillisecondes(), trace.getResultat(), trace.getResultat().getLibelle(),
                    trace.getLignesLues(), trace.getLignesAcceptees(), trace.getLignesRefusees(), trace.getRaisonRefusFichier(),
                    trace.getRefus(), trace.getEffets(), trace.getLancePar(), trace.getArchive());
        }
    }

    private final ImportDonneesRepository journalRepository;
    private final ImportService importService;
    private final PlanificateurImports planificateur;
    private final ParametresService parametresService;
    private final MongoTemplate mongoTemplate;

    public List<EtatSource> sources() {
        return List.of(SourceImport.values()).stream().map(source -> new EtatSource(source, source.getLibelle(), source.getSysteme(),
                "data/" + source.getDossier(), source.getFichiersAttendus(), source.frequence(parametresService.actuels().imports()).getLibelle(),
                planificateur.prochain(source), importService.enAttente(source).size(),
                journalRepository.findFirstBySourceOrderByDebutDesc(source).map(ImportReponse::depuis).orElse(null), format(source)))
                .toList();
    }

    public PageResultat<ImportReponse> journal(SourceImport source, ResultatImport resultat, int page, int taille) {
        PageRequest pagination = PageRequest.of(Math.max(page, 0), Math.clamp(taille, 1, 100), Sort.by(Sort.Direction.DESC, "debut"));
        Criteria criteres = where("numero").exists(true);
        if (source != null) {
            criteres = criteres.and("source").is(source);
        }
        if (resultat != null) {
            criteres = criteres.and("resultat").is(resultat);
        }
        Query requete = Query.query(criteres).with(pagination);
        List<ImportDonnees> elements = mongoTemplate.find(requete, ImportDonnees.class);
        var resultatPage = PageableExecutionUtils.getPage(elements, pagination,
                () -> mongoTemplate.count(Query.of(requete).limit(-1).skip(-1), ImportDonnees.class));
        return PageResultat.depuis(resultatPage, ImportReponse::depuis);
    }

    public ImportReponse consulter(String id) {
        return ImportReponse.depuis(trace(id));
    }

    /** Lignes refusées d'un import, en CSV pour un tableur (séparateur « ; », UTF-8 avec marque d'ordre). */
    public String refusEnCsv(String id) {
        ImportDonnees trace = trace(id);
        StringBuilder csv = new StringBuilder("﻿Ligne;Champ;Valeur;Raison\n");
        trace.getRefus().forEach(refus -> csv.append(refus.ligne()).append(';').append(cellule(refus.champ())).append(';')
                .append(cellule(refus.valeur())).append(';').append(cellule(refus.raison())).append('\n'));
        return csv.toString();
    }

    private ImportDonnees trace(String id) {
        return journalRepository.findById(id).orElseThrow(() ->
                new ErreurMetierException(HttpStatus.NOT_FOUND, "IMPORT_INTROUVABLE", "Cet import n'existe pas."));
    }

    private static String cellule(String texte) {
        String valeur = texte == null ? "" : texte.replace("\"", "\"\"");
        return valeur.contains(";") || valeur.contains("\"") || valeur.contains("\n") ? "\"" + valeur + "\"" : valeur;
    }

    /** Format attendu de chaque source, affiché sur la page « Sources et formats ». */
    static List<Colonne> format(SourceImport source) {
        return switch (source) {
            case MATURITE -> List.of(new Colonne("codeVerger", "texte", "verger existant et non archivé (V-0001…)"),
                    new Colonne("date", "date", "jj/mm/aaaa, pas dans le futur"), new Colonne("heure", "heure", "hh:mm"),
                    new Colonne("indice", "entier", "0 à 100 %"), new Colonne("capteur", "texte", "facultatif"));
            case METEO -> List.of(new Colonne("delegation", "texte", "délégation de Sfax (SAKIET_EZZIT…)"),
                    new Colonne("date", "date", "jj/mm/aaaa, pas dans le futur"), new Colonne("heure", "heure", "hh:mm"),
                    new Colonne("temperature", "décimal", "-10 à 55 °C"), new Colonne("pluieMm", "décimal", "0 à 300 mm"),
                    new Colonne("humidite", "entier", "0 à 100 %"), new Colonne("ventKmh", "décimal", "0 à 200 km/h"));
            case CAPACITE_PRESSOIRS -> List.of(new Colonne("codePressoir", "texte", "pressoir existant (PR-01…)"),
                    new Colonne("date", "date", "AAAA-MM-JJ, aujourd'hui ou à venir"), new Colonne("maximumKg", "entier", "0 à 1 000 000 kg"));
            case REFERENTIELS -> List.of(new Colonne("code", "texte", "clé de l'import : VAR-01, PR-01, TR-01, BN-01, V-0001…"),
                    new Colonne("nom", "texte", "obligatoire (sauf vergers)"),
                    new Colonne("varietes", "champs", "rendementMoyenKgParHectare, moisDebutRecolte, moisFinRecolte"),
                    new Colonne("pressoirs", "champs", "delegation, latitude, longitude, capaciteJournaliereKg, telephone"),
                    new Colonne("ressources", "champs", "type, capaciteKg (benne), quantite (matériel), matricule, etat"),
                    new Colonne("vergers", "champs", "mise à jour seulement : nom, superficieHa, nombreArbres"));
        };
    }
}
