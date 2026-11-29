package tn.oliveconnect;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.mongodb.core.geo.GeoJsonPoint;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.MediaType;

import com.jayway.jsonpath.JsonPath;

import tn.oliveconnect.alerte.Alerte;
import tn.oliveconnect.demande.DemandeRecolte;
import tn.oliveconnect.notification.Notification;
import tn.oliveconnect.parametres.FrequenceImport;
import tn.oliveconnect.parametres.Parametres;
import tn.oliveconnect.parametres.ParametresRepository;
import tn.oliveconnect.parametres.ParametresService;
import tn.oliveconnect.pressoir.CapacitePressoir;
import tn.oliveconnect.pressoir.Reception;
import tn.oliveconnect.referentiel.Pressoir;
import tn.oliveconnect.referentiel.PressoirRepository;
import tn.oliveconnect.referentiel.Variete;
import tn.oliveconnect.referentiel.VarieteRepository;
import tn.oliveconnect.ressource.Equipe;
import tn.oliveconnect.ressource.EquipeRepository;
import tn.oliveconnect.ressource.EtatRessource;
import tn.oliveconnect.ressource.Ressource;
import tn.oliveconnect.ressource.RessourceRepository;
import tn.oliveconnect.ressource.TypeRessource;
import tn.oliveconnect.tournee.Tournee;
import tn.oliveconnect.utilisateur.Delegation;
import tn.oliveconnect.utilisateur.Role;
import tn.oliveconnect.utilisateur.StatutCompte;
import tn.oliveconnect.utilisateur.Utilisateur;
import tn.oliveconnect.verger.Verger;

/**
 * Base des tests qui ont besoin de tournées : paramètres, variété, pressoirs, ressources (tracteurs, bennes, une équipe
 * de deux ouvriers) et comptes de chaque profil. Les tournées sont créées par la vraie planification.
 */
public abstract class TestAvecTournees extends TestAvecComptes {

    protected static final LocalDate AUJOURD_HUI = LocalDate.now(ZoneId.of("Africa/Tunis"));

    @Autowired
    protected ParametresRepository parametresRepository;

    @Autowired
    protected ParametresService parametresService;

    @Autowired
    protected VarieteRepository varieteRepository;

    @Autowired
    protected PressoirRepository pressoirRepository;

    @Autowired
    protected RessourceRepository ressourceRepository;

    @Autowired
    protected EquipeRepository equipeRepository;

    protected String jetonSalma;
    protected String jetonKarim;
    protected String jetonSami;
    protected String jetonFethi;
    protected String jetonRim;
    protected String jetonAli;
    protected String jetonHela;
    protected Utilisateur ali;
    protected Utilisateur hela;
    protected Utilisateur karim;
    protected Utilisateur sami;
    protected Utilisateur rim;
    protected Utilisateur fethi;
    protected String varieteId;
    protected String elAmra;
    protected String tracteur;
    protected String tracteurDeReserve;
    protected String benneDeuxTonnes;
    protected String benneTroisTonnes;
    protected String benneDeReserve;
    protected String ouvrierA;
    protected String ouvrierB;

    @BeforeEach
    void preparerLesTournees() throws Exception {
        for (Class<?> collection : List.of(Verger.class, DemandeRecolte.class, Alerte.class, Tournee.class, Ressource.class,
                Equipe.class, Reception.class, CapacitePressoir.class)) {
            mongoTemplate.remove(new Query(), collection);
        }
        parametresRepository.save(new Parametres(Parametres.IDENTIFIANT,
                new Parametres.Campagne(AUJOURD_HUI.minusDays(30), AUJOURD_HUI.plusDays(90)),
                new Parametres.ReglesMetier(70, 110, 500, 24),
                new Parametres.Imports(FrequenceImport.CHAQUE_JOUR, FrequenceImport.TOUTES_LES_15_MINUTES,
                        FrequenceImport.TOUTES_LES_15_MINUTES),
                new Parametres.Notifications(true, false), new Parametres.Securite(8, 5, 15), Instant.now(), "test"));
        parametresService.relireDepuisLaBase();

        Variete chemlali = new Variete();
        chemlali.setCode("VAR-01");
        chemlali.setNom("Chemlali");
        chemlali.setRendementMoyenKgParHectare(3000);
        chemlali.setMoisDebutRecolte(11);
        chemlali.setMoisFinRecolte(2);
        varieteId = varieteRepository.save(chemlali).getId();

        Pressoir pressoir = new Pressoir();
        pressoir.setCode("PR-01");
        pressoir.setNom("Huilerie El Amra");
        pressoir.setDelegation(Delegation.SAKIET_EZZIT);
        pressoir.setLocalisation(new GeoJsonPoint(10.75, 34.80));
        pressoir.setCapaciteJournaliereKg(20000);
        elAmra = pressoirRepository.save(pressoir).getId();

        Equipe equipe = new Equipe();
        equipe.setCode("EQ-01");
        equipe.setNom("Équipe A");
        String equipeA = equipeRepository.save(equipe).getId();
        tracteur = ressource("TR-01", TypeRessource.TRACTEUR, null, null);
        tracteurDeReserve = ressource("TR-02", TypeRessource.TRACTEUR, null, null);
        benneDeuxTonnes = ressource("BN-01", TypeRessource.BENNE, 2000, null);
        benneTroisTonnes = ressource("BN-02", TypeRessource.BENNE, 3000, null);
        benneDeReserve = ressource("BN-03", TypeRessource.BENNE, 3000, null);
        ouvrierA = ressource("OUV-001", TypeRessource.OUVRIER, null, equipeA);
        ouvrierB = ressource("OUV-002", TypeRessource.OUVRIER, null, equipeA);

        jetonSalma = jetonDe(creerPersonnel("Salma", "Chaabane", "+21698200001", Role.RESPONSABLE_COLLECTE, StatutCompte.ACTIF));
        karim = creerPersonnel("Karim", "Trabelsi", "+21698200002", Role.CHEF_EQUIPE, StatutCompte.ACTIF);
        jetonKarim = jetonDe(karim);
        sami = creerPersonnel("Sami", "Bouaziz", "+21698200003", Role.CHEF_EQUIPE, StatutCompte.ACTIF);
        jetonSami = jetonDe(sami);
        fethi = creerPersonnel("Fethi", "Ayadi", "+21698200004", Role.RESPONSABLE_PRESSOIR, StatutCompte.ACTIF);
        fethi.setPressoirId(elAmra);
        utilisateurRepository.save(fethi);
        jetonFethi = jetonDe(fethi);
        rim = creerPersonnel("Rim", "Gharbi", "+21698200005", Role.RESPONSABLE_LOGISTIQUE, StatutCompte.ACTIF);
        jetonRim = jetonDe(rim);
        ali = creerAgriculteur("Ali", "Ben Salah", "+21698123412", "01234567", Delegation.SAKIET_EZZIT, StatutCompte.ACTIF);
        jetonAli = jetonDe(ali);
        hela = creerAgriculteur("Hela", "Frikha", "+21697111333", "03456789", Delegation.AGAREB, StatutCompte.ACTIF);
        jetonHela = jetonDe(hela);
    }

    /** Tournée planifiée ce jour-là pour Karim vers El Amra : deux vergers (3 500 et 1 500 kg), un tracteur, deux bennes, deux ouvriers. */
    protected String tourneePlanifiee(LocalDate date) throws Exception {
        String demandeAli = demandeValidee(jetonAli, "Verger Nord", 3500);
        String demandeHela = demandeValidee(jetonHela, "Verger d'Agareb", 1500);
        return JsonPath.read(mockMvc.perform(post("/api/collecte/tournees").header("Authorization", jetonSalma)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"date":"%s","demandeIds":["%s","%s"],"chefEquipeId":"%s","pressoirId":"%s","ressourceIds":["%s","%s","%s","%s","%s"]}
                        """.formatted(date, demandeAli, demandeHela, karim.getId(), elAmra, tracteur, benneDeuxTonnes,
                        benneTroisTonnes, ouvrierA, ouvrierB)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
    }

    protected String demandeValidee(String jeton, String nomVerger, int quantite) throws Exception {
        String verger = JsonPath.read(mockMvc.perform(post("/api/agriculteur/vergers").header("Authorization", jeton)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"nom":"%s","latitude":34.81,"longitude":10.77,"delegation":"SAKIET_EZZIT","superficieHa":4.5,"nombreArbres":380,"varieteId":"%s"}
                        """.formatted(nomVerger, varieteId))).andReturn().getResponse().getContentAsString(), "$.id");
        String demande = JsonPath.read(mockMvc.perform(post("/api/agriculteur/demandes").header("Authorization", jeton)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"vergerId":"%s","type":"URGENTE","dateSouhaitee":"%s","quantiteEstimeeKg":%d}
                        """.formatted(verger, AUJOURD_HUI, quantite))).andReturn().getResponse().getContentAsString(), "$.id");
        mockMvc.perform(post("/api/collecte/demandes/" + demande + "/valider").header("Authorization", jetonSalma)
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().isOk());
        return demande;
    }

    protected String ressource(String code, TypeRessource type, Integer capacite, String equipeId) {
        Ressource ressource = new Ressource();
        ressource.setCode(code);
        ressource.setType(type);
        ressource.setNom(type.getLibelle() + " " + code);
        ressource.setCapaciteKg(capacite);
        ressource.setEquipeId(equipeId);
        ressource.setEtat(EtatRessource.DISPONIBLE);
        return ressourceRepository.save(ressource).getId();
    }

    protected List<String> titresNotificationsDe(Utilisateur compte) {
        return mongoTemplate.find(Query.query(Criteria.where("destinataireId").is(compte.getId())), Notification.class)
                .stream().map(Notification::getTitre).toList();
    }
}
