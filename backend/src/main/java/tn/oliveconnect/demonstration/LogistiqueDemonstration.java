package tn.oliveconnect.demonstration;

import java.time.Clock;
import java.time.LocalDate;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import tn.oliveconnect.logistique.ApprovisionnementRepository;
import tn.oliveconnect.logistique.ApprovisionnementService;
import tn.oliveconnect.logistique.IndisponibiliteRepository;
import tn.oliveconnect.logistique.IndisponibiliteService;
import tn.oliveconnect.logistique.MotifIndisponibilite;
import tn.oliveconnect.ressource.EtatRessource;
import tn.oliveconnect.ressource.Ressource;
import tn.oliveconnect.ressource.TypeRessource;
import tn.oliveconnect.tournee.StatutTournee;
import tn.oliveconnect.tournee.Tournee;
import tn.oliveconnect.utilisateur.Utilisateur;
import tn.oliveconnect.utilisateur.UtilisateurRepository;

/**
 * Données de démonstration du responsable logistique Rim Gharbi (profil « dev », seulement si aucune indisponibilité
 * n'existe) : seuils de stock (filets sous le seuil), deux commandes, un congé d'ouvrier, et une panne d'une ressource
 * déjà affectée à la tournée à venir de Karim, pour montrer un conflit à régler par un remplacement.
 */
@Component
@Profile("dev")
@Order(9)
@RequiredArgsConstructor
public class LogistiqueDemonstration implements ApplicationRunner {

    private static final Logger journal = LoggerFactory.getLogger(LogistiqueDemonstration.class);

    private final UtilisateurRepository utilisateurRepository;
    private final IndisponibiliteRepository indisponibiliteRepository;
    private final IndisponibiliteService indisponibiliteService;
    private final ApprovisionnementRepository approvisionnementRepository;
    private final ApprovisionnementService approvisionnementService;
    private final MongoTemplate mongoTemplate;
    private final Clock horloge;

    @Override
    public void run(ApplicationArguments arguments) {
        Utilisateur rim = utilisateurRepository.findByEmail("rim.gharbi@oliveconnect.tn").orElse(null);
        if (rim == null || indisponibiliteRepository.count() > 0 || approvisionnementRepository.count() > 0) {
            return;
        }
        LocalDate aujourdhui = LocalDate.now(horloge);

        // Seuils de stock : les filets passent sous le seuil
        materiel("Filets").ifPresent(filets -> {
            approvisionnementService.changerSeuil(filets.getId(), 48);
            approvisionnementService.creer(new ApprovisionnementService.CommandeRequete(filets.getId(), null, 10, "AgriSfax",
                    aujourdhui.plusDays(4), true), rim);
        });
        materiel("Peignes").ifPresent(peignes -> {
            approvisionnementService.changerSeuil(peignes.getId(), 4);
            approvisionnementService.creer(new ApprovisionnementService.CommandeRequete(peignes.getId(), "Peigne vibreur de rechange", 2,
                    "OliTech", null, false), rim);
        });
        materiel("Caisses").ifPresent(caisses -> approvisionnementService.changerSeuil(caisses.getId(), 200));

        // Un ouvrier en congé deux jours
        premiere(TypeRessource.OUVRIER).ifPresent(ouvrier -> indisponibiliteService.creer(new IndisponibiliteService.IndisponibiliteRequete(
                ouvrier.getId(), aujourdhui.plusDays(1), aujourdhui.plusDays(2), MotifIndisponibilite.CONGE, "Mariage dans la famille"), rim));

        // Une benne de la prochaine tournée planifiée tombe en panne : conflit à régler
        mongoTemplate.find(Query.query(Criteria.where("date").gt(aujourdhui).and("statut").is(StatutTournee.PLANIFIEE))
                .with(Sort.by("date")).limit(1), Tournee.class).stream().findFirst()
                .flatMap(tournee -> tournee.getAffectations().stream().filter(affectation -> affectation.type() == TypeRessource.BENNE)
                        .findFirst().map(benne -> new Object[] { tournee, benne }))
                .ifPresent(paire -> {
                    Tournee tournee = (Tournee) paire[0];
                    Tournee.Affectation benne = (Tournee.Affectation) paire[1];
                    indisponibiliteService.creer(new IndisponibiliteService.IndisponibiliteRequete(benne.ressourceId(), tournee.getDate(),
                            tournee.getDate().plusDays(1), MotifIndisponibilite.PANNE, "Hayon cassé"), rim);
                });
        journal.info("Données de démonstration de la logistique créées");
    }

    private java.util.Optional<Ressource> materiel(String debutNom) {
        return mongoTemplate.find(Query.query(Criteria.where("type").is(TypeRessource.MATERIEL).and("nom").regex("^" + debutNom)),
                Ressource.class).stream().findFirst();
    }

    private java.util.Optional<Ressource> premiere(TypeRessource type) {
        return mongoTemplate.find(Query.query(Criteria.where("type").is(type).and("etat").is(EtatRessource.DISPONIBLE))
                .with(Sort.by("code")).limit(1), Ressource.class).stream().findFirst();
    }
}
