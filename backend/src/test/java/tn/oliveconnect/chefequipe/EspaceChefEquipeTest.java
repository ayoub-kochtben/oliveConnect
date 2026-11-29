package tn.oliveconnect.chefequipe;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;

import tn.oliveconnect.TestAvecTournees;
import tn.oliveconnect.demande.DemandeRecolte;
import tn.oliveconnect.demande.DemandeRecolteRepository;
import tn.oliveconnect.demande.StatutDemande;
import tn.oliveconnect.tournee.StatutTournee;
import tn.oliveconnect.tournee.Tournee;
import tn.oliveconnect.tournee.TourneeRepository;
import tn.oliveconnect.verger.StatutRecolte;
import tn.oliveconnect.verger.VergerRepository;

/**
 * Espace du chef d'équipe : ses tournées seulement, départ le jour prévu, saisie sur le terrain,
 * retrait d'un verger, problèmes signalés, livraison au pressoir et répartition des bennes selon les quantités récoltées.
 */
class EspaceChefEquipeTest extends TestAvecTournees {

    @Autowired
    private TourneeRepository tourneeRepository;

    @Autowired
    private DemandeRecolteRepository demandeRepository;

    @Autowired
    private VergerRepository vergerRepository;

    // --- Droits et lecture ---

    @Test
    void un_chef_ne_voit_et_ne_demarre_que_ses_tournees() throws Exception {
        String tournee = tourneePlanifiee(AUJOURD_HUI);

        mockMvc.perform(get("/api/chef-equipe/tournees").header("Authorization", jetonKarim))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].numero", is("T-0001")))
                .andExpect(jsonPath("$[0].etapes", hasSize(2)));
        mockMvc.perform(get("/api/chef-equipe/tournees").header("Authorization", jetonSami))
                .andExpect(jsonPath("$", hasSize(0)));
        demarrer(tournee, jetonSami, "{}")
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code", is("TOURNEE_D_UN_AUTRE_CHEF")));
        mockMvc.perform(get("/api/chef-equipe/tournees").header("Authorization", jetonAli))
                .andExpect(status().isForbidden());
    }

    @Test
    void les_tournees_a_venir_et_la_fiche_d_un_verger_sont_lisibles() throws Exception {
        String tournee = tourneePlanifiee(AUJOURD_HUI.plusDays(2));

        mockMvc.perform(get("/api/chef-equipe/tournees?periode=A_VENIR").header("Authorization", jetonKarim))
                .andExpect(jsonPath("$", hasSize(1)));
        mockMvc.perform(get("/api/chef-equipe/tournees/" + tournee + "/etapes/1/verger").header("Authorization", jetonKarim))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nom", is("Verger Nord")))
                .andExpect(jsonPath("$.nomAgriculteur", is("Ali Ben Salah")))
                .andExpect(jsonPath("$.telephoneAgriculteur", is("+21698123412")))
                .andExpect(jsonPath("$.quantiteEstimeeKg", is(3500)));
    }

    // --- Départ ---

    @Test
    void une_tournee_ne_demarre_que_le_jour_prevu() throws Exception {
        String tournee = tourneePlanifiee(AUJOURD_HUI.plusDays(1));

        demarrer(tournee, jetonKarim, "{}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("TOURNEE_PAS_AUJOURDHUI")));
    }

    @Test
    void le_depart_passe_tournee_et_demandes_en_cours_et_previent_les_agriculteurs() throws Exception {
        String tournee = tourneePlanifiee(AUJOURD_HUI);

        demarrer(tournee, jetonKarim, """
                {"presences":[{"nomEquipe":"Équipe A","presents":1}],"commentaire":"Départ 7 h 30"}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.statut", is("EN_COURS")))
                .andExpect(jsonPath("$.presences[0].prevus", is(2)))
                .andExpect(jsonPath("$.presences[0].presents", is(1)))
                .andExpect(jsonPath("$.commentaireDepart", is("Départ 7 h 30")))
                .andExpect(jsonPath("$.problemes", hasSize(0)));

        assertThat(demandeRepository.findAll()).extracting(DemandeRecolte::getStatut).containsOnly(StatutDemande.EN_COURS);
        assertThat(titresNotificationsDe(ali)).anyMatch(titre -> titre.startsWith("Collecte en cours"));
        assertThat(smsEnvoyesA(ali.getTelephone())).anyMatch(texte -> texte.contains("en route"));
        demarrer(tournee, jetonKarim, "{}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("TOURNEE_DEJA_DEMARREE")));
    }

    @Test
    void une_ressource_absente_au_depart_previent_la_logistique() throws Exception {
        String tournee = tourneePlanifiee(AUJOURD_HUI);

        demarrer(tournee, jetonKarim, """
                {"controles":[{"ressourceId":"%s","present":false,"commentaire":"pas au dépôt"}]}""".formatted(benneTroisTonnes))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.problemes", hasSize(1)))
                .andExpect(jsonPath("$.problemes[0].type", is("RESSOURCE_ABSENTE")))
                .andExpect(jsonPath("$.problemes[0].codeRessource", is("BN-02")))
                .andExpect(jsonPath("$.controlesDepart[?(@.code == 'BN-02')].present", org.hamcrest.Matchers.hasItem(false)));

        assertThat(titresNotificationsDe(rim)).anyMatch(titre -> titre.startsWith("Ressource absente"));
    }

    // --- Saisie ---

    @Test
    void la_saisie_refuse_les_quantites_impossibles_et_met_a_jour_l_etat_du_verger() throws Exception {
        String tournee = tourneePlanifiee(AUJOURD_HUI);
        saisir(tournee, 1, 100, 10, "EN_RECOLTE").andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("TOURNEE_PAS_EN_COURS")));
        demarrer(tournee, jetonKarim, "{}").andExpect(status().isOk());

        saisir(tournee, 1, -5, 10, "EN_RECOLTE").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.champs.quantiteRecolteeKg", containsString("négative")));
        saisir(tournee, 1, 11000, 10, "EN_RECOLTE").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.champs.quantiteRecolteeKg", containsString("trois fois")));
        saisir(tournee, 1, 2100, 50, "EN_RECOLTE").andExpect(status().isOk())
                .andExpect(jsonPath("$.etapes[0].quantiteRecolteeKg", is(2100)))
                .andExpect(jsonPath("$.etapes[0].avancementPourcent", is(50)))
                .andExpect(jsonPath("$.quantiteRecolteeKg", is(2100)))
                .andExpect(jsonPath("$.avancementPourcent", is(25)));

        String vergerId = tourneeRepository.findById(tournee).orElseThrow().getEtapes().get(0).vergerId();
        assertThat(vergerRepository.findById(vergerId).orElseThrow().getStatutRecolte()).isEqualTo(StatutRecolte.EN_RECOLTE);
        assertThat(titresNotificationsDe(ali)).anyMatch(titre -> titre.startsWith("Récolte en cours"));

        // Un avancement de 100 % termine la récolte du verger
        saisir(tournee, 1, 3400, 100, "EN_RECOLTE").andExpect(status().isOk())
                .andExpect(jsonPath("$.etapes[0].statutVerger", is("RECOLTE")));
        assertThat(vergerRepository.findById(vergerId).orElseThrow().getStatutRecolte()).isEqualTo(StatutRecolte.RECOLTE);
    }

    // --- Retrait d'un verger ---

    @Test
    void un_verger_retire_remet_sa_demande_validee_mais_pas_le_dernier() throws Exception {
        String tournee = tourneePlanifiee(AUJOURD_HUI);
        demarrer(tournee, jetonKarim, "{}").andExpect(status().isOk());

        mockMvc.perform(post("/api/chef-equipe/tournees/" + tournee + "/etapes/2/retirer").header("Authorization", jetonKarim)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"motif\":\"Verger pas mûr\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.etapes[1].retiree", is(true)))
                .andExpect(jsonPath("$.quantiteEstimeeKg", is(3500)));
        Tournee.Etape retiree = tourneeRepository.findById(tournee).orElseThrow().getEtapes().get(1);
        DemandeRecolte demande = demandeRepository.findById(retiree.demandeId()).orElseThrow();
        assertThat(demande.getStatut()).isEqualTo(StatutDemande.VALIDEE);
        assertThat(demande.getTourneeId()).isNull();

        mockMvc.perform(post("/api/chef-equipe/tournees/" + tournee + "/etapes/1/retirer").header("Authorization", jetonKarim)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"motif\":\"Pluie\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("DERNIER_VERGER")));
    }

    // --- Problèmes ---

    @Test
    void une_panne_signalee_exige_la_ressource_et_previent_la_logistique() throws Exception {
        String tournee = tourneePlanifiee(AUJOURD_HUI);
        demarrer(tournee, jetonKarim, "{}").andExpect(status().isOk());

        signaler(tournee, """
                {"type":"PANNE_RESSOURCE","description":"Embrayage"}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.champs.ressourceId", containsString("ressource")));
        signaler(tournee, """
                {"type":"PANNE_RESSOURCE","ressourceId":"%s","ordreEtape":1,"description":"Embrayage"}""".formatted(tracteur))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.problemes[0].libelleType", is("Panne d'une ressource")))
                .andExpect(jsonPath("$.problemes[0].nomVerger", is("Verger Nord")))
                .andExpect(jsonPath("$.problemes[0].traite", is(false)));
        assertThat(titresNotificationsDe(rim)).anyMatch(titre -> titre.startsWith("Panne d'une ressource"));
    }

    // --- Livraison et pesée ---

    @Test
    void la_livraison_exige_des_vergers_recoltes_puis_previent_le_pressoir_et_repartit_selon_les_quantites_recoltees() throws Exception {
        String tournee = tourneePlanifiee(AUJOURD_HUI);
        demarrer(tournee, jetonKarim, "{}").andExpect(status().isOk());
        saisir(tournee, 1, 1000, 100, "RECOLTE").andExpect(status().isOk());

        livrer(tournee).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code", is("VERGERS_NON_RECOLTES")))
                .andExpect(jsonPath("$.message", containsString("Verger d'Agareb")));

        saisir(tournee, 2, 3000, 100, "RECOLTE").andExpect(status().isOk());
        livrer(tournee).andExpect(status().isOk())
                .andExpect(jsonPath("$.statut", is("LIVREE")))
                .andExpect(jsonPath("$.quantiteRecolteeKg", is(4000)));
        assertThat(titresNotificationsDe(fethi)).anyMatch(titre -> titre.contains("en route"));

        // 1 000 et 3 000 kg récoltés (au lieu de 3 500 et 1 500 estimés) : 25 % et 75 % du poids de la benne
        mockMvc.perform(post("/api/pressoir/receptions").header("Authorization", jetonFethi)
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"tourneeId":"%s","benneId":"%s","poidsNetKg":2000,"aciditePourcent":0.5}
                                """.formatted(tournee, benneDeuxTonnes)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.parts[0].poidsKg", is(500)))
                .andExpect(jsonPath("$.parts[1].poidsKg", is(1500)));
        assertThat(tourneeRepository.findById(tournee).orElseThrow().getStatut()).isEqualTo(StatutTournee.LIVREE);
    }

    // --- Outils ---

    private ResultActions demarrer(String tournee, String jeton, String corps) throws Exception {
        return mockMvc.perform(post("/api/chef-equipe/tournees/" + tournee + "/demarrer").header("Authorization", jeton)
                .contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    private ResultActions saisir(String tournee, int ordre, int quantite, int avancement, String etat) throws Exception {
        return mockMvc.perform(put("/api/chef-equipe/tournees/" + tournee + "/etapes/" + ordre).header("Authorization", jetonKarim)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"quantiteRecolteeKg":%d,"avancementPourcent":%d,"statutVerger":"%s"}""".formatted(quantite, avancement, etat)));
    }

    private ResultActions signaler(String tournee, String corps) throws Exception {
        return mockMvc.perform(post("/api/chef-equipe/tournees/" + tournee + "/problemes").header("Authorization", jetonKarim)
                .contentType(MediaType.APPLICATION_JSON).content(corps));
    }

    private ResultActions livrer(String tournee) throws Exception {
        return mockMvc.perform(post("/api/chef-equipe/tournees/" + tournee + "/livrer").header("Authorization", jetonKarim));
    }
}
