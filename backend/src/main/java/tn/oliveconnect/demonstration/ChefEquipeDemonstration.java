package tn.oliveconnect.demonstration;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import tn.oliveconnect.demande.DemandeRecolteService;
import tn.oliveconnect.demande.DemandeRequete;
import tn.oliveconnect.demande.DemandesCollecteService;
import tn.oliveconnect.demande.TypeRecolte;
import tn.oliveconnect.parametres.Parametres;
import tn.oliveconnect.parametres.ParametresService;
import tn.oliveconnect.ressource.TypeRessource;
import tn.oliveconnect.tournee.PlanificationRequete;
import tn.oliveconnect.tournee.PlanificationService;
import tn.oliveconnect.tournee.Tournee;
import tn.oliveconnect.utilisateur.Utilisateur;
import tn.oliveconnect.utilisateur.UtilisateurRepository;
import tn.oliveconnect.verger.Verger;
import tn.oliveconnect.verger.VergerRepository;

/**
 * Données de démonstration du chef d'équipe Karim Trabelsi (profil « dev », seulement s'il n'a aucune tournée à partir d'aujourd'hui) :
 * une tournée d'aujourd'hui prête à démarrer (deux vergers, tracteur, bennes, équipe A) et une tournée à venir,
 * pour montrer le départ, la saisie sur le terrain et la livraison sans rien préparer à la main.
 */
@Component
@Profile("dev")
@Order(8)
@RequiredArgsConstructor
public class ChefEquipeDemonstration implements ApplicationRunner {

    private static final Logger journal = LoggerFactory.getLogger(ChefEquipeDemonstration.class);

    private final UtilisateurRepository utilisateurRepository;
    private final VergerRepository vergerRepository;
    private final DemandeRecolteService demandeService;
    private final DemandesCollecteService demandesCollecteService;
    private final PlanificationService planificationService;
    private final ParametresService parametresService;
    private final MongoTemplate mongoTemplate;
    private final Clock horloge;

    @Override
    public void run(ApplicationArguments arguments) {
        Utilisateur karim = compte("karim.trabelsi@oliveconnect.tn");
        Utilisateur salma = compte("salma.chaabane@oliveconnect.tn");
        Utilisateur mounir = compte("mounir.karray@oliveconnect.tn");
        Utilisateur youssef = compte("youssef.ellouze@oliveconnect.tn");
        Utilisateur hela = compte("hela.frikha@oliveconnect.tn");
        LocalDate aujourdhui = LocalDate.now(horloge);
        // Karim a déjà des tournées passées (historique du pressoir) : on ne regarde que celles d'aujourd'hui et à venir
        if (karim == null || salma == null || mounir == null || youssef == null || hela == null
                || mongoTemplate.exists(Query.query(Criteria.where("chefEquipeId").is(karim.getId()).and("date").gte(aujourdhui)), Tournee.class)) {
            return;
        }
        Parametres.Campagne campagne = parametresService.actuels().campagne();
        if (aujourdhui.isBefore(campagne.debut()) || aujourdhui.plusDays(3).isAfter(campagne.fin())) {
            return;
        }
        Verger henchaUn = verger(mounir, "El Hencha 1");
        Verger thyna = verger(youssef, "Oliveraie de Thyna");
        Verger agareb = verger(hela, "Agareb 1");
        if (henchaUn == null || thyna == null || agareb == null) {
            return;
        }

        List<String> demandesDuJour = List.of(
                demandeValidee(henchaUn, mounir, aujourdhui, 1800, "Entrée par le portail bleu.", salma),
                demandeValidee(thyna, youssef, aujourdhui, 2600, null, salma));
        planifier(aujourdhui, demandesDuJour, karim, salma, "Commencer par El Hencha 1, accès difficile après 15 h.");

        LocalDate plusTard = aujourdhui.plusDays(3);
        planifier(plusTard, List.of(demandeValidee(agareb, hela, plusTard, 2000, null, salma)), karim, salma, null);
        journal.info("Tournées de démonstration créées pour le chef d'équipe {}", karim.getNomComplet());
    }

    private void planifier(LocalDate date, List<String> demandes, Utilisateur chef, Utilisateur salma, String consigne) {
        PlanificationService.Options options = planificationService.options(date);
        if (options.chefs().stream().noneMatch(candidat -> candidat.id().equals(chef.getId())) || options.pressoirs().isEmpty()) {
            return;
        }
        List<String> ressources = new ArrayList<>();
        options.ressources().stream().filter(ressource -> ressource.type() == TypeRessource.TRACTEUR).findFirst()
                .ifPresent(tracteur -> ressources.add(tracteur.id()));
        options.ressources().stream().filter(ressource -> ressource.type() == TypeRessource.BENNE).limit(2)
                .forEach(benne -> ressources.add(benne.id()));
        options.equipes().stream().filter(equipe -> !equipe.ouvriersDisponibles().isEmpty()).findFirst()
                .ifPresent(equipe -> ressources.addAll(equipe.ouvriersDisponibles()));
        options.ressources().stream().filter(ressource -> ressource.type() == TypeRessource.MATERIEL).limit(1)
                .forEach(materiel -> ressources.add(materiel.id()));
        planificationService.creer(new PlanificationRequete(date, demandes, chef.getId(), options.pressoirs().getFirst().id(),
                ressources, consigne), salma.getId());
    }

    private String demandeValidee(Verger verger, Utilisateur agriculteur, LocalDate date, int quantite, String commentaire,
            Utilisateur salma) {
        String demande = demandeService.declarer(new DemandeRequete(verger.getId(), TypeRecolte.URGENTE, date, quantite, commentaire),
                agriculteur.getId()).id();
        demandesCollecteService.valider(demande, null, salma.getId());
        return demande;
    }

    private Verger verger(Utilisateur agriculteur, String nom) {
        return vergerRepository.findByAgriculteurIdOrderByNomAsc(agriculteur.getId()).stream()
                .filter(verger -> verger.getNom().equals(nom)).findFirst().orElse(null);
    }

    private Utilisateur compte(String email) {
        return utilisateurRepository.findByEmail(email).orElse(null);
    }
}
