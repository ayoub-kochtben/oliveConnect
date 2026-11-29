package tn.oliveconnect.logistique;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.LocalDate;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import com.jayway.jsonpath.JsonPath;

import tn.oliveconnect.TestAvecTournees;
import tn.oliveconnect.ressource.Ressource;
import tn.oliveconnect.ressource.TypeRessource;

/**
 * Espace du responsable logistique : périodes d'indisponibilité, effet sur la planification, calendrier, remplacement
 * d'une ressource dans une tournée, traitement des problèmes signalés par les chefs, accueil et approvisionnements.
 */
class EspaceLogistiqueTest extends TestAvecTournees {

    @BeforeEach
    void viderLaLogistique() {
        mongoTemplate.remove(new Query(), Indisponibilite.class);
        mongoTemplate.remove(new Query(), Approvisionnement.class);
    }

    // --- Indisponibilités ---

    @Test
    void une_periode_doit_etre_coherente_et_ne_pas_chevaucher_une_autre() throws Exception {
        indisponibilite(tracteur, AUJOURD_HUI.plusDays(2), AUJOURD_HUI.plusDays(1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.champs.fin", containsString("même jour ou après")));
        indisponibilite(tracteur, AUJOURD_HUI.minusDays(1), AUJOURD_HUI)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.champs.debut", containsString("passé")));
        indisponibilite(tracteur, AUJOURD_HUI.plusDays(1), AUJOURD_HUI.plusDays(3))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.codeRessource", is("TR-01")))
                .andExpect(jsonPath("$.libelleMotif", is("Panne")));
        indisponibilite(tracteur, AUJOURD_HUI.plusDays(3), AUJOURD_HUI.plusDays(5))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("INDISPONIBILITE_EN_DOUBLE")));
    }

    @Test
    void une_ressource_indisponible_n_est_ni_proposee_ni_planifiable_ce_jour_la() throws Exception {
        LocalDate jour = AUJOURD_HUI.plusDays(2);
        indisponibilite(tracteur, jour, jour).andExpect(status().isCreated());

        mockMvc.perform(get("/api/collecte/planification/options?date=" + jour).header("Authorization", jetonSalma))
                .andExpect(jsonPath("$.ressources[?(@.code == 'TR-01')]", hasSize(0)))
                .andExpect(jsonPath("$.ressources[?(@.code == 'TR-02')]", hasSize(1)));
        String demande = demandeValidee(jetonAli, "Verger Nord", 3500);
        mockMvc.perform(post("/api/collecte/planification/verification").header("Authorization", jetonSalma)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"date":"%s","demandeIds":["%s"],"chefEquipeId":"%s","pressoirId":"%s","ressourceIds":["%s"]}
                                """.formatted(jour, demande, karim.getId(), elAmra, tracteur)))
                .andExpect(jsonPath("$.conflits[0]", containsString("indisponible ce jour-là")));
    }

    @Test
    void une_indisponibilite_signale_la_tournee_qui_utilise_la_ressource_et_le_calendrier_montre_le_conflit() throws Exception {
        LocalDate jour = AUJOURD_HUI.plusDays(2);
        String tournee = tourneePlanifiee(jour);

        indisponibilite(tracteur, jour, jour.plusDays(1))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.tournees", hasSize(1)))
                .andExpect(jsonPath("$.tournees[0].id", is(tournee)));
        assertThat(titresNotificationsDe(utilisateurRepository.findByTelephone("+21698200001").orElseThrow()))
                .anyMatch(titre -> titre.contains("TR-01 indisponible"));

        mockMvc.perform(get("/api/logistique/calendrier?du=" + jour + "&au=" + jour.plusDays(6) + "&type=TRACTEUR")
                        .header("Authorization", jetonRim))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jours", hasSize(7)))
                .andExpect(jsonPath("$.conflits", is(1)))
                .andExpect(jsonPath("$.lignes[0].code", is("TR-01")))
                .andExpect(jsonPath("$.lignes[0].cases[0].numeroTournee", is("T-0001")))
                .andExpect(jsonPath("$.lignes[0].cases[0].conflit", is(true)))
                .andExpect(jsonPath("$.lignes[0].cases[1].libelleMotif", is("Panne")))
                .andExpect(jsonPath("$.lignes[0].cases[1].conflit", is(false)));
        mockMvc.perform(get("/api/logistique/accueil").header("Authorization", jetonRim))
                .andExpect(jsonPath("$.aTraiter[?(@.type == 'CONFLIT')].titre", hasItem("TR-01 indisponible")));
    }

    // --- Remplacement ---

    @Test
    void le_remplacement_propose_les_ressources_libres_et_previent_le_chef() throws Exception {
        String tournee = tourneePlanifiee(AUJOURD_HUI.plusDays(1));

        mockMvc.perform(get("/api/logistique/tournees/" + tournee + "/remplacements/options?ressourceId=" + benneTroisTonnes)
                        .header("Authorization", jetonRim))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ancienne.code", is("BN-02")))
                .andExpect(jsonPath("$.candidates", hasSize(1)))
                .andExpect(jsonPath("$.candidates[0].code", is("BN-03")));
        remplacer(tournee, benneTroisTonnes, benneDeuxTonnes, "Panne")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("RESSOURCE_NON_LIBRE")));
        remplacer(tournee, benneTroisTonnes, benneDeReserve, "")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.champs.motif", containsString("motif")));
        remplacer(tournee, benneTroisTonnes, benneDeReserve, "Hayon cassé")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.affectations[?(@.code == 'BN-03')]", hasSize(1)))
                .andExpect(jsonPath("$.affectations[?(@.code == 'BN-02')]", hasSize(0)))
                .andExpect(jsonPath("$.remplacements[0].nouveauCode", is("BN-03")));
        assertThat(titresNotificationsDe(karim)).anyMatch(titre -> titre.startsWith("Ressource remplacée"));
    }

    @Test
    void un_probleme_signale_par_le_chef_est_traite_et_la_panne_devient_une_indisponibilite() throws Exception {
        String tournee = tourneePlanifiee(AUJOURD_HUI);
        mockMvc.perform(post("/api/chef-equipe/tournees/" + tournee + "/demarrer").header("Authorization", jetonKarim)
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isOk());
        String reponse = mockMvc.perform(post("/api/chef-equipe/tournees/" + tournee + "/problemes").header("Authorization", jetonKarim)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"type":"PANNE_RESSOURCE","ressourceId":"%s","description":"Embrayage"}""".formatted(tracteur)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String identifiant = JsonPath.read(reponse, "$.problemes[0].identifiant");

        mockMvc.perform(get("/api/logistique/accueil").header("Authorization", jetonRim))
                .andExpect(jsonPath("$.aTraiter[?(@.type == 'PROBLEME')]", hasSize(1)));
        mockMvc.perform(post("/api/logistique/tournees/" + tournee + "/problemes/" + identifiant + "/traiter").header("Authorization", jetonRim)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"reponse":"Garage prévenu","indisponibleJusquAu":"%s"}""".formatted(AUJOURD_HUI.plusDays(2))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.problemes[0].traite", is(true)))
                .andExpect(jsonPath("$.problemes[0].reponse", is("Garage prévenu")));
        mockMvc.perform(get("/api/logistique/indisponibilites").header("Authorization", jetonRim))
                .andExpect(jsonPath("$[0].codeRessource", is("TR-01")))
                .andExpect(jsonPath("$[0].fin", is(AUJOURD_HUI.plusDays(2).toString())));
        assertThat(titresNotificationsDe(karim)).anyMatch(titre -> titre.startsWith("Problème pris en compte"));
    }

    // --- Approvisionnements ---

    @Test
    void une_commande_recue_augmente_le_stock_et_un_stock_bas_est_a_traiter() throws Exception {
        String filets = ressource("MAT-01", TypeRessource.MATERIEL, null, null);
        Ressource materiel = ressourceRepository.findById(filets).orElseThrow();
        materiel.setQuantite(40);
        ressourceRepository.save(materiel);
        mockMvc.perform(put("/api/logistique/stocks/" + filets + "/seuil").header("Authorization", jetonRim)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"seuilStock\":48}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sousLeSeuil", is(true)));
        mockMvc.perform(get("/api/logistique/accueil").header("Authorization", jetonRim))
                .andExpect(jsonPath("$.aTraiter[?(@.type == 'STOCK')]", hasSize(1)));

        mockMvc.perform(post("/api/logistique/approvisionnements").header("Authorization", jetonRim)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"materielId\":\"%s\",\"quantite\":0}".formatted(filets)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.champs.quantite", containsString("entre 1")));
        String commande = JsonPath.read(mockMvc.perform(post("/api/logistique/approvisionnements").header("Authorization", jetonRim)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"materielId":"%s","quantite":20,"fournisseur":"AgriSfax"}""".formatted(filets)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.numero", is("AP-0001")))
                .andExpect(jsonPath("$.statut", is("A_COMMANDER")))
                .andReturn().getResponse().getContentAsString(), "$.id");
        mockMvc.perform(post("/api/logistique/approvisionnements/" + commande + "/commander").header("Authorization", jetonRim))
                .andExpect(jsonPath("$.statut", is("COMMANDEE")));
        mockMvc.perform(post("/api/logistique/approvisionnements/" + commande + "/recevoir").header("Authorization", jetonRim))
                .andExpect(jsonPath("$.statut", is("RECUE")));
        assertThat(ressourceRepository.findById(filets).orElseThrow().getQuantite()).isEqualTo(60);
        mockMvc.perform(post("/api/logistique/approvisionnements/" + commande + "/annuler").header("Authorization", jetonRim))
                .andExpect(status().isConflict());
    }

    @Test
    void les_autres_roles_n_ont_pas_acces_a_la_logistique() throws Exception {
        mockMvc.perform(get("/api/logistique/accueil").header("Authorization", jetonKarim)).andExpect(status().isForbidden());
        mockMvc.perform(get("/api/logistique/accueil").header("Authorization", jetonAli)).andExpect(status().isForbidden());
    }

    // --- Outils ---

    private ResultActions indisponibilite(String ressourceId, LocalDate debut, LocalDate fin) throws Exception {
        return mockMvc.perform(post("/api/logistique/indisponibilites").header("Authorization", jetonRim)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"ressourceId":"%s","debut":"%s","fin":"%s","motif":"PANNE","detail":"Boîte de vitesses"}
                        """.formatted(ressourceId, debut, fin)));
    }

    private ResultActions remplacer(String tournee, String ancienne, String nouvelle, String motif) throws Exception {
        return mockMvc.perform(post("/api/logistique/tournees/" + tournee + "/remplacements").header("Authorization", jetonRim)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"ancienneRessourceId":"%s","nouvelleRessourceId":"%s","motif":"%s"}""".formatted(ancienne, nouvelle, motif)));
    }
}
