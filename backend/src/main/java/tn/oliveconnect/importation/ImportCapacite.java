package tn.oliveconnect.importation;

import static org.springframework.data.mongodb.core.query.Criteria.where;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import tn.oliveconnect.pressoir.CapacitePressoir;
import tn.oliveconnect.pressoir.CapacitePressoirRepository;
import tn.oliveconnect.referentiel.Pressoir;
import tools.jackson.databind.JsonNode;

/**
 * Import de la capacité de traitement envoyée par le système du pressoir (fichier capacite*.json) :
 * [{ "codePressoir": "PR-01", "date": "2026-12-02", "maximumKg": 20000 }, …].
 * Contrôles : pressoir connu et non archivé, date d'aujourd'hui ou à venir, capacité de 0 à 1 000 000 kg.
 * Choix retenu : la capacité publiée par un responsable du pressoir l'emporte ; l'import ne remplit que les jours
 * sans publication (ou déjà remplis par un import précédent).
 */
@Component
@RequiredArgsConstructor
public class ImportCapacite implements TraitementImport<ImportCapacite.Ligne> {

    static final String MOTIF_IMPORT = "Import du système du pressoir";

    record Ligne(Pressoir pressoir, LocalDate date, int maximumKg) {
    }

    private final MongoTemplate mongoTemplate;
    private final CapacitePressoirRepository capaciteRepository;
    private final Clock horloge;

    @Override
    public SourceImport source() {
        return SourceImport.CAPACITE_PRESSOIRS;
    }

    @Override
    public Analyse<Ligne> analyser(String nomFichier, byte[] contenu) {
        LecteurFichiers.Json json = LecteurFichiers.lireJson(contenu);
        if (json.raisonRefus() != null) {
            return Analyse.fichierRefuse(json.raisonRefus());
        }
        Set<String> codes = json.objets().stream().map(objet -> LecteurFichiers.texte(objet, "codePressoir"))
                .filter(code -> code != null).collect(Collectors.toSet());
        Map<String, Pressoir> pressoirs = mongoTemplate.find(Query.query(where("code").in(codes).and("archive").is(false)), Pressoir.class)
                .stream().collect(Collectors.toMap(Pressoir::getCode, Function.identity()));
        LocalDate aujourdhui = LocalDate.now(horloge);
        Set<String> dejaVus = new HashSet<>();
        Analyse.Construction<Ligne> analyse = new Analyse.Construction<>();
        for (int rang = 0; rang < json.objets().size(); rang++) {
            JsonNode objet = json.objets().get(rang);
            int numero = rang + 1;
            analyse.lue();
            String code = LecteurFichiers.texte(objet, "codePressoir");
            String texteDate = LecteurFichiers.texte(objet, "date");
            LocalDate date = texteDate == null ? null : LecteurFichiers.date(texteDate);
            Integer maximum = LecteurFichiers.entier(LecteurFichiers.texte(objet, "maximumKg"));
            Pressoir pressoir = code == null ? null : pressoirs.get(code);
            if (pressoir == null) {
                analyse.refuser(numero, "codePressoir", code, "Pressoir inconnu ou archivé");
            } else if (date == null) {
                analyse.refuser(numero, "date", texteDate, "Date invalide (AAAA-MM-JJ)");
            } else if (date.isBefore(aujourdhui)) {
                analyse.refuser(numero, "date", texteDate, "Date passée");
            } else if (maximum == null || maximum < 0 || maximum > 1_000_000) {
                analyse.refuser(numero, "maximumKg", LecteurFichiers.texte(objet, "maximumKg"), "Doit être entre 0 et 1 000 000 kg");
            } else if (!dejaVus.add(code + "|" + date)) {
                analyse.refuser(numero, "codePressoir", code, "Même pressoir et même jour en double dans le fichier");
            } else {
                analyse.accepter(new Ligne(pressoir, date, maximum));
            }
        }
        return analyse.terminer();
    }

    @Override
    public List<String> enregistrer(String nomFichier, List<Ligne> lignes, String numeroImport) {
        int remplies = 0;
        int gardees = 0;
        for (Ligne ligne : lignes) {
            CapacitePressoir capacite = capaciteRepository.findByPressoirIdAndDate(ligne.pressoir().getId(), ligne.date()).orElse(null);
            if (capacite != null && capacite.getAuteurId() != null) {
                gardees++;
                continue;
            }
            if (capacite == null) {
                capacite = new CapacitePressoir();
                capacite.setPressoirId(ligne.pressoir().getId());
                capacite.setDate(ligne.date());
            }
            capacite.setMaximumKg(ligne.maximumKg());
            capacite.setMotif(MOTIF_IMPORT);
            capacite.setAuteurId(null);
            capacite.setNomAuteur("Système du pressoir");
            capacite.setDateModification(horloge.instant());
            capaciteRepository.save(capacite);
            remplies++;
        }
        List<String> effets = new ArrayList<>();
        effets.add(remplies + " capacité(s) journalière(s) enregistrée(s)");
        if (gardees > 0) {
            effets.add(gardees + " jour(s) gardé(s) : capacité déjà publiée par le responsable du pressoir");
        }
        return effets;
    }
}
