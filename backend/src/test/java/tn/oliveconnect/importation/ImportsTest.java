package tn.oliveconnect.importation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;

import com.jayway.jsonpath.JsonPath;

import tn.oliveconnect.TestAvecTournees;
import tn.oliveconnect.alerte.Alerte;
import tn.oliveconnect.parametres.FrequenceImport;
import tn.oliveconnect.pressoir.CapacitePressoir;
import tn.oliveconnect.referentiel.Variete;
import tn.oliveconnect.ressource.Ressource;
import tn.oliveconnect.ressource.TypeRessource;
import tn.oliveconnect.utilisateur.Role;
import tn.oliveconnect.utilisateur.StatutCompte;
import tn.oliveconnect.verger.StatutRecolte;
import tn.oliveconnect.verger.Verger;
import tn.oliveconnect.verger.VergerRepository;

/**
 * Imports automatiques des données externes : contrôle de conformité ligne par ligne, résultat partiel ou refusé,
 * séries temporelles, alerte de maturité automatique sans doublon, capacité des pressoirs, référentiels par code,
 * archivage des fichiers, planification et droits de la page d'administration.
 */
class ImportsTest extends TestAvecTournees {

    private static final DateTimeFormatter JOUR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Path DOSSIER = Path.of("target/imports-test").toAbsolutePath();

    @Autowired
    private ImportService importService;

    @Autowired
    private PlanificateurImports planificateur;

    @Autowired
    private VergerRepository vergerRepository;

    private String hier;
    private String codeVerger;
    private String jetonAdministrateur;

    @BeforeEach
    void preparerLesImports() throws Exception {
        mongoTemplate.remove(new Query(), ImportDonnees.class);
        mongoTemplate.remove(new Query(), ReleveMaturite.class);
        mongoTemplate.remove(new Query(), ReleveMeteo.class);
        vider(DOSSIER);
        hier = LocalDate.now(ZoneId.of("Africa/Tunis")).minusDays(1).format(JOUR);
        demandeValidee(jetonAli, "Verger Nord", 3500);
        codeVerger = vergerRepository.findByAgriculteurIdOrderByNomAsc(ali.getId()).getFirst().getCode();
        jetonAdministrateur = jetonDe(creerPersonnel("Mahran", "Admin", "+21698200099", Role.ADMINISTRATEUR, StatutCompte.ACTIF));
    }

    // --- Maturité ---

    @Test
    void les_lignes_non_conformes_sont_refusees_et_les_autres_gardees() throws Exception {
        deposer("maturite", "maturite_20261201.csv", """
                codeVerger;date;heure;indice;capteur
                %s;%s;08:00;64;CAP-12
                V-9981;%s;08:00;60;CAP-01
                %s;%s;09:00;130;CAP-12
                %s;31/02/2026;09:00;50;CAP-12
                %s;%s;10:00;66
                """.formatted(codeVerger, hier, hier, codeVerger, hier, codeVerger, codeVerger, hier));

        ImportDonnees trace = importService.importer(SourceImport.MATURITE, null).getFirst();

        assertThat(trace.getResultat()).isEqualTo(ResultatImport.PARTIEL);
        assertThat(trace.getLignesLues()).isEqualTo(5);
        assertThat(trace.getLignesAcceptees()).isEqualTo(1);
        assertThat(trace.getRefus()).extracting(ImportDonnees.LigneRefusee::raison)
                .containsExactly("Verger inconnu ou archivé", "Doit être un entier entre 0 et 100", "Date invalide (jj/mm/aaaa)",
                        "5 colonnes attendues");
        assertThat(mongoTemplate.count(new Query(), ReleveMaturite.class)).isEqualTo(1);
        assertThat(vergerRepository.findByAgriculteurIdOrderByNomAsc(ali.getId()).getFirst().getNiveauMaturite()).isEqualTo(64);
        assertThat(trace.getArchive()).startsWith("maturite/archive/");
        assertThat(importService.enAttente(SourceImport.MATURITE)).isEmpty();
    }

    @Test
    void un_fichier_aux_entetes_inattendus_est_refuse_sans_rien_enregistrer() throws Exception {
        deposer("maturite", "maturite_20261202.csv", "verger;jour;indice\n%s;%s;80\n".formatted(codeVerger, hier));

        ImportDonnees trace = importService.importer(SourceImport.MATURITE, "Test").getFirst();

        assertThat(trace.getResultat()).isEqualTo(ResultatImport.FICHIER_REFUSE);
        assertThat(trace.getRaisonRefusFichier()).contains("Entête inattendue");
        assertThat(mongoTemplate.count(new Query(), ReleveMaturite.class)).isZero();
        assertThat(titresNotificationsDe(utilisateurRepository.findByTelephone("+21698200099").orElseThrow()))
                .anyMatch(titre -> titre.startsWith("Import fichier refusé"));
    }

    @Test
    void au_dela_du_seuil_une_seule_alerte_automatique_est_creee_et_le_verger_devient_mur() throws Exception {
        deposer("maturite", "maturite_20261203.csv", "codeVerger;date;heure;indice;capteur\n%s;%s;08:00;74;CAP-12\n".formatted(codeVerger, hier));
        importService.importer(SourceImport.MATURITE, null);
        deposer("maturite", "maturite_20261204.csv", "codeVerger;date;heure;indice;capteur\n%s;%s;11:00;78;CAP-12\n".formatted(codeVerger, hier));
        importService.importer(SourceImport.MATURITE, null);

        List<Alerte> alertes = mongoTemplate.find(Query.query(Criteria.where("automatique").is(true)), Alerte.class);
        assertThat(alertes).hasSize(1);
        assertThat(alertes.getFirst().getDescription()).contains("74 %");
        Verger verger = vergerRepository.findByAgriculteurIdOrderByNomAsc(ali.getId()).getFirst();
        assertThat(verger.getNiveauMaturite()).isEqualTo(78);
        assertThat(verger.getStatutRecolte()).isEqualTo(StatutRecolte.MUR);
        assertThat(titresNotificationsDe(ali)).anyMatch(titre -> titre.contains("est mûr"));
        mockMvc.perform(get("/api/collecte/alertes").header("Authorization", jetonSalma))
                .andExpect(jsonPath("$.elements[0].automatique", is(true)));
    }

    // --- Météo et capacité ---

    @Test
    void la_meteo_alimente_la_serie_temporelle_et_signale_les_fortes_pluies() throws Exception {
        deposer("meteo", "meteo_20261201.csv", """
                delegation;date;heure;temperature;pluieMm;humidite;ventKmh
                AGAREB;%s;08:00;14,5;22;88;12
                SAKIET_EZZIT;%s;08:00;15;2;70;8
                LUNE;%s;08:00;15;2;70;8
                """.formatted(hier, hier, hier));

        ImportDonnees trace = importService.importer(SourceImport.METEO, null).getFirst();

        assertThat(trace.getLignesAcceptees()).isEqualTo(2);
        assertThat(trace.getEffets()).anyMatch(effet -> effet.startsWith("Fortes pluies") && effet.contains("Agareb"));
        assertThat(mongoTemplate.count(new Query(), ReleveMeteo.class)).isEqualTo(2);
    }

    @Test
    void la_capacite_publiee_par_le_responsable_n_est_pas_ecrasee_par_l_import() throws Exception {
        LocalDate demain = AUJOURD_HUI.plusDays(1);
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put("/api/pressoir/capacites/" + demain)
                .header("Authorization", jetonFethi).contentType(MediaType.APPLICATION_JSON)
                .content("{\"maximumKg\":9000,\"motif\":\"Maintenance\"}")).andExpect(status().isOk());
        deposer("pressoirs", "capacite.json", """
                [{"codePressoir":"PR-01","date":"%s","maximumKg":15000},
                 {"codePressoir":"PR-01","date":"%s","maximumKg":18000},
                 {"codePressoir":"PR-99","date":"%s","maximumKg":1000}]""".formatted(demain, AUJOURD_HUI.plusDays(2), demain));

        ImportDonnees trace = importService.importer(SourceImport.CAPACITE_PRESSOIRS, null).getFirst();

        assertThat(trace.getResultat()).isEqualTo(ResultatImport.PARTIEL);
        assertThat(trace.getEffets()).contains("1 capacité(s) journalière(s) enregistrée(s)");
        List<CapacitePressoir> capacites = mongoTemplate.find(new Query().with(org.springframework.data.domain.Sort.by("date")), CapacitePressoir.class);
        assertThat(capacites).extracting(CapacitePressoir::getMaximumKg).containsExactly(9000, 18000);
    }

    // --- Référentiels ---

    @Test
    void le_referentiel_est_mis_a_jour_par_code_sans_doublon_ni_changement_de_type() throws Exception {
        deposer("referentiels", "varietes.json", """
                [{"code":"VAR-01","nom":"Chemlali de Sfax","rendementMoyenKgParHectare":3200,"moisDebutRecolte":11,"moisFinRecolte":1},
                 {"code":"VAR-07","nom":"Zalmati","rendementMoyenKgParHectare":2600,"moisDebutRecolte":12,"moisFinRecolte":2}]""");
        deposer("referentiels", "ressources.json", """
                [{"code":"BN-01","type":"TRACTEUR","nom":"Erreur de type"},
                 {"code":"BN-12","type":"BENNE","nom":"Benne 4 t","capaciteKg":4000}]""");

        List<ImportDonnees> traces = importService.importer(SourceImport.REFERENTIELS, null);

        assertThat(traces).hasSize(2);
        assertThat(mongoTemplate.findAll(Variete.class)).extracting(Variete::getNom).containsExactlyInAnyOrder("Chemlali de Sfax", "Zalmati");
        assertThat(traces.get(0).getRefus()).extracting(ImportDonnees.LigneRefusee::raison)
                .containsExactly("Le type d'une ressource ne change pas (Benne)");
        assertThat(mongoTemplate.findOne(Query.query(Criteria.where("code").is("BN-12")), Ressource.class).getType()).isEqualTo(TypeRessource.BENNE);
        // Le compteur est avancé : la prochaine variété créée dans l'application prend VAR-08
        mockMvc.perform(post("/api/administration/referentiels/varietes").header("Authorization", jetonAdministrateur)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"nom":"Chetoui","rendementMoyenKgParHectare":2800,"moisDebutRecolte":11,"moisFinRecolte":1}"""))
                .andExpect(jsonPath("$.code", is("VAR-08")));
    }

    // --- Planification ---

    @Test
    void chaque_jour_veut_dire_a_deux_heures_du_matin_et_sinon_l_intervalle_de_la_frequence() {
        Instant soir = LocalDate.of(2026, 12, 2).atTime(22, 0).atZone(ZoneId.of("Africa/Tunis")).toInstant();
        Instant nuit = LocalDate.of(2026, 12, 3).atTime(1, 0).atZone(ZoneId.of("Africa/Tunis")).toInstant();
        Instant deuxHeures = LocalDate.of(2026, 12, 3).atTime(2, 0).atZone(ZoneId.of("Africa/Tunis")).toInstant();

        assertThat(planificateur.prochaine(FrequenceImport.CHAQUE_JOUR, soir)).isEqualTo(deuxHeures);
        assertThat(planificateur.prochaine(FrequenceImport.CHAQUE_JOUR, nuit)).isEqualTo(deuxHeures);
        assertThat(planificateur.prochaine(FrequenceImport.TOUTES_LES_15_MINUTES, soir)).isEqualTo(soir.plusSeconds(900));
    }

    // --- Page d'administration ---

    @Test
    void l_administrateur_verifie_un_fichier_sans_rien_enregistrer_puis_l_importe() throws Exception {
        MockMultipartFile fichier = new MockMultipartFile("fichier", "maturite_20261205.csv", "text/csv",
                "codeVerger;date;heure;indice;capteur\n%s;%s;08:00;55;CAP-1\nV-0;%s;08:00;55;CAP-1\n".formatted(codeVerger, hier, hier)
                        .getBytes(StandardCharsets.UTF_8));

        mockMvc.perform(multipart("/api/administration/imports/MATURITE/verification").file(fichier).header("Authorization", jetonAdministrateur))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lignesAcceptees", is(1)))
                .andExpect(jsonPath("$.lignesRefusees", is(1)));
        assertThat(mongoTemplate.count(new Query(), ReleveMaturite.class)).isZero();

        String id = JsonPath.read(mockMvc.perform(multipart("/api/administration/imports/MATURITE/fichier").file(fichier)
                        .header("Authorization", jetonAdministrateur))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.resultat", is("PARTIEL")))
                .andExpect(jsonPath("$.lancePar", is("Mahran Admin")))
                .andReturn().getResponse().getContentAsString(), "$.id");
        mockMvc.perform(get("/api/administration/imports?source=MATURITE").header("Authorization", jetonAdministrateur))
                .andExpect(jsonPath("$.elements", hasSize(1)));
        mockMvc.perform(get("/api/administration/imports/" + id + "/refus").header("Authorization", jetonAdministrateur))
                .andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content().string(containsString("Verger inconnu")));
        mockMvc.perform(get("/api/administration/imports/sources").header("Authorization", jetonAdministrateur))
                .andExpect(jsonPath("$", hasSize(4)))
                .andExpect(jsonPath("$[2].dernier.numero", is("IMP-0001")));
    }

    @Test
    void un_fichier_au_nom_inattendu_est_refuse_et_les_autres_roles_n_ont_pas_acces() throws Exception {
        MockMultipartFile fichier = new MockMultipartFile("fichier", "../secret.csv", "text/csv", "x".getBytes(StandardCharsets.UTF_8));
        mockMvc.perform(multipart("/api/administration/imports/MATURITE/fichier").file(fichier).header("Authorization", jetonAdministrateur))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code", is("FICHIER_INATTENDU")));
        mockMvc.perform(post("/api/administration/imports/lancer").header("Authorization", jetonRim)).andExpect(status().isForbidden());
        mockMvc.perform(post("/api/administration/imports/METEO/lancer").header("Authorization", jetonAdministrateur))
                .andExpect(jsonPath("$[0].resultat", is("AUCUN_FICHIER")));
    }

    // --- Outils ---

    private void deposer(String sousDossier, String nom, String contenu) throws IOException {
        Path dossier = DOSSIER.resolve(sousDossier);
        Files.createDirectories(dossier);
        Files.writeString(dossier.resolve(nom), contenu, StandardCharsets.UTF_8);
    }

    private static void vider(Path dossier) throws IOException {
        if (!Files.exists(dossier)) {
            return;
        }
        try (Stream<Path> fichiers = Files.walk(dossier)) {
            fichiers.sorted(Comparator.reverseOrder()).filter(chemin -> !chemin.equals(dossier)).forEach(chemin -> chemin.toFile().delete());
        }
    }
}
