package tn.oliveconnect.logistique;

import static org.springframework.data.mongodb.core.query.Criteria.where;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import tn.oliveconnect.ressource.EtatRessource;
import tn.oliveconnect.ressource.Ressource;
import tn.oliveconnect.ressource.TypeRessource;
import tn.oliveconnect.tournee.StatutTournee;
import tn.oliveconnect.tournee.Tournee;

/**
 * Accueil du responsable logistique (maquette LG1) : ressources libres aujourd'hui et demain, ressources indisponibles,
 * ce qui est « à traiter » (ressource indisponible dans une tournée, problème signalé par un chef d'équipe, matériel sous
 * son seuil) et la charge des 3 prochains jours.
 */
@Service
@RequiredArgsConstructor
public class AccueilLogistiqueService {

    /** Tournées surveillées pour les conflits : aujourd'hui et les 14 jours suivants. */
    static final int HORIZON_JOURS = 14;

    public record Disponibilite(TypeRessource type, String libelle, long total, long libresAujourdhui, long libresDemain) {
    }

    public enum TypeATraiter { CONFLIT, PROBLEME, STOCK }

    /** Une action attendue de la logistique. */
    public record ATraiter(TypeATraiter type, String titre, String detail, String tourneeId, String ressourceId,
            String problemeIdentifiant, LocalDate date) {
    }

    public record Charge(LocalDate date, int tournees, int bennes, int ouvriers, int tracteurs) {
    }

    public record Accueil(LocalDate date, List<Disponibilite> disponibilites, long indisponiblesAujourdhui, List<ATraiter> aTraiter,
            List<Charge> charge, long commandesEnCours) {
    }

    private final MongoTemplate mongoTemplate;
    private final IndisponibiliteService indisponibiliteService;
    private final ApprovisionnementService approvisionnementService;
    private final ApprovisionnementRepository approvisionnementRepository;
    private final Clock horloge;

    public Accueil accueil() {
        LocalDate aujourdhui = LocalDate.now(horloge);
        LocalDate demain = aujourdhui.plusDays(1);
        List<Ressource> ressources = mongoTemplate.find(Query.query(where("archivee").is(false)), Ressource.class);
        List<Tournee> tournees = mongoTemplate.find(Query.query(where("date").gte(aujourdhui).lte(aujourdhui.plusDays(HORIZON_JOURS))
                .and("statut").in(StatutTournee.ACTIVES)).with(Sort.by("date", "numero")), Tournee.class);
        Set<String> indisponiblesAujourdhui = indisponibiliteService.indisponiblesLe(aujourdhui);
        Set<String> indisponiblesDemain = indisponibiliteService.indisponiblesLe(demain);
        Set<String> occupeesAujourdhui = occupees(tournees, aujourdhui);
        Set<String> occupeesDemain = occupees(tournees, demain);

        List<Disponibilite> disponibilites = new ArrayList<>();
        for (TypeRessource type : TypeRessource.values()) {
            List<Ressource> duType = ressources.stream().filter(ressource -> ressource.getType() == type).toList();
            disponibilites.add(new Disponibilite(type, type.getLibelle(), duType.size(),
                    duType.stream().filter(ressource -> libre(ressource, indisponiblesAujourdhui, occupeesAujourdhui)).count(),
                    duType.stream().filter(ressource -> libre(ressource, indisponiblesDemain, occupeesDemain)).count()));
        }

        List<ATraiter> aTraiter = new ArrayList<>();
        // Ressource indisponible ce jour-là mais affectée à une tournée encore modifiable
        for (Tournee tournee : tournees) {
            if (!IndisponibiliteService.REMPLACABLES.contains(tournee.getStatut())) {
                continue;
            }
            Set<String> indisponibles = tournee.getDate().equals(aujourdhui) ? indisponiblesAujourdhui
                    : indisponibiliteService.indisponiblesLe(tournee.getDate());
            for (Tournee.Affectation affectation : tournee.getAffectations()) {
                Ressource ressource = ressources.stream().filter(candidate -> candidate.getId().equals(affectation.ressourceId()))
                        .findFirst().orElse(null);
                boolean horsService = ressource != null && ressource.getEtat() != EtatRessource.DISPONIBLE;
                if (indisponibles.contains(affectation.ressourceId()) || horsService) {
                    aTraiter.add(new ATraiter(TypeATraiter.CONFLIT, affectation.code() + " indisponible",
                            "Affecté à " + tournee.getNumero() + " le " + tournee.getDate().format(IndisponibiliteService.FORMAT_DATE)
                                    + " (" + tournee.getNomChefEquipe() + ")", tournee.getId(), affectation.ressourceId(), null, tournee.getDate()));
                }
            }
        }
        // Problèmes de ressource signalés par les chefs d'équipe et pas encore traités
        for (Tournee tournee : tournees) {
            for (Tournee.Probleme probleme : tournee.getProblemes()) {
                if (!probleme.traite() && probleme.type().concerneUneRessource()) {
                    aTraiter.add(new ATraiter(TypeATraiter.PROBLEME, probleme.type().getLibelle()
                            + (probleme.codeRessource() == null ? "" : " · " + probleme.codeRessource()),
                            probleme.description() + " · " + tournee.getNumero() + " (" + probleme.nomAuteur() + ")",
                            tournee.getId(), probleme.ressourceId(), probleme.identifiant(), tournee.getDate()));
                }
            }
        }
        // Matériel sous son seuil
        approvisionnementService.stocks().stream().filter(ApprovisionnementService.Stock::sousLeSeuil).forEach(stock ->
                aTraiter.add(new ATraiter(TypeATraiter.STOCK, stock.nom() + " : stock bas", stock.quantite() + " en stock, seuil "
                        + stock.seuilStock() + (stock.enCommande() > 0 ? " · " + stock.enCommande() + " en commande" : ""),
                        null, stock.id(), null, null)));

        List<Charge> charge = new ArrayList<>();
        for (int decalage = 0; decalage < 3; decalage++) {
            LocalDate jour = aujourdhui.plusDays(decalage);
            List<Tournee> duJour = tournees.stream().filter(tournee -> tournee.getDate().equals(jour)).toList();
            charge.add(new Charge(jour, duJour.size(), compter(duJour, TypeRessource.BENNE), compter(duJour, TypeRessource.OUVRIER),
                    compter(duJour, TypeRessource.TRACTEUR)));
        }
        long commandes = approvisionnementRepository.countByStatutIn(List.of(StatutApprovisionnement.A_COMMANDER, StatutApprovisionnement.COMMANDEE));
        return new Accueil(aujourdhui, disponibilites, indisponiblesAujourdhui.size(), aTraiter, charge, commandes);
    }

    private static boolean libre(Ressource ressource, Set<String> indisponibles, Set<String> occupees) {
        return ressource.getEtat() == EtatRessource.DISPONIBLE && !indisponibles.contains(ressource.getId())
                && !occupees.contains(ressource.getId());
    }

    private static Set<String> occupees(List<Tournee> tournees, LocalDate jour) {
        Set<String> occupees = new HashSet<>();
        tournees.stream().filter(tournee -> tournee.getDate().equals(jour))
                .forEach(tournee -> tournee.getAffectations().forEach(affectation -> occupees.add(affectation.ressourceId())));
        return occupees;
    }

    private static int compter(List<Tournee> tournees, TypeRessource type) {
        return (int) tournees.stream().flatMap(tournee -> tournee.getAffectations().stream())
                .filter(affectation -> affectation.type() == type).count();
    }
}
