package tn.oliveconnect.logistique;

import static org.springframework.data.mongodb.core.aggregation.Aggregation.match;
import static org.springframework.data.mongodb.core.aggregation.Aggregation.newAggregation;
import static org.springframework.data.mongodb.core.aggregation.Aggregation.project;
import static org.springframework.data.mongodb.core.aggregation.Aggregation.sort;
import static org.springframework.data.mongodb.core.aggregation.Aggregation.unwind;
import static org.springframework.data.mongodb.core.query.Criteria.where;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.bson.Document;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.aggregation.TypedAggregation;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import lombok.RequiredArgsConstructor;
import tn.oliveconnect.common.exception.ErreurMetierException;
import tn.oliveconnect.ressource.EquipeRepository;
import tn.oliveconnect.ressource.EtatRessource;
import tn.oliveconnect.ressource.Ressource;
import tn.oliveconnect.ressource.TypeRessource;
import tn.oliveconnect.tournee.StatutTournee;
import tn.oliveconnect.tournee.Tournee;

/**
 * Calendrier des ressources (cas « consulter le calendrier des ressources ») : pour chaque ressource et chaque jour,
 * la tournée qui l'utilise, la période d'indisponibilité qui la couvre, et un conflit quand les deux se superposent.
 *
 * Agrégation MongoDB sur les tournées de la période :
 * { $match: { date: { $gte: du, $lte: au }, statut: { $in: [actives] } } },
 * { $unwind: "$affectations" },
 * { $project: { ressourceId: "$affectations.ressourceId", date: 1, numero: 1, statut: 1 } },
 * { $sort: { date: 1 } }
 * L'index (affectations.ressourceId, date) des tournées sert aussi ce calcul.
 */
@Service
@RequiredArgsConstructor
public class CalendrierService {

    /** Une case du calendrier : ressource × jour. */
    public record Case(LocalDate date, String tourneeId, String numeroTournee, StatutTournee statutTournee,
            String indisponibiliteId, MotifIndisponibilite motif, String libelleMotif, boolean conflit) {
    }

    public record Ligne(String ressourceId, String code, TypeRessource type, String libelleType, String nom, Integer capaciteKg,
            String nomEquipe, EtatRessource etat, String libelleEtat, List<Case> cases) {
    }

    public record Calendrier(LocalDate du, LocalDate au, List<LocalDate> jours, List<Ligne> lignes, int conflits) {
    }

    private record Occupation(String tourneeId, String numero, StatutTournee statut) {
    }

    private final MongoTemplate mongoTemplate;
    private final IndisponibiliteService indisponibiliteService;
    private final EquipeRepository equipeRepository;

    public Calendrier calendrier(LocalDate du, LocalDate au, TypeRessource type) {
        if (au.isBefore(du) || au.isAfter(du.plusDays(30))) {
            throw new ErreurMetierException(HttpStatus.BAD_REQUEST, "PERIODE_INVALIDE", "Choisissez une période de 1 à 31 jours.");
        }
        List<LocalDate> jours = du.datesUntil(au.plusDays(1)).toList();

        // Tournées de la période, une ligne par ressource affectée (agrégation)
        Map<String, Map<LocalDate, Occupation>> occupations = new HashMap<>();
        TypedAggregation<Tournee> agregation = newAggregation(Tournee.class,
                match(where("date").gte(du).lte(au).and("statut").in(StatutTournee.ACTIVES)),
                unwind("affectations"),
                project("date", "numero", "statut").and("affectations.ressourceId").as("ressourceId").and("_id").as("tourneeId"),
                sort(Sort.by("date")));
        for (Document ligne : mongoTemplate.aggregate(agregation, Document.class)) {
            String ressourceId = ligne.getString("ressourceId");
            if (ressourceId == null) {
                continue;
            }
            LocalDate date = enDate(ligne.get("date"));
            occupations.computeIfAbsent(ressourceId, cle -> new HashMap<>()).put(date, new Occupation(
                    String.valueOf(ligne.get("tourneeId")), ligne.getString("numero"), StatutTournee.valueOf(ligne.getString("statut"))));
        }
        Map<String, List<Indisponibilite>> periodes = new HashMap<>();
        indisponibiliteService.periodes(du, au).forEach(periode ->
                periodes.computeIfAbsent(periode.getRessourceId(), cle -> new ArrayList<>()).add(periode));

        Map<String, String> equipes = new LinkedHashMap<>();
        equipeRepository.findAll().forEach(equipe -> equipes.put(equipe.getId(), equipe.getNom()));
        Criteria criteres = where("archivee").is(false);
        if (type != null) {
            criteres = criteres.and("type").is(type);
        }
        List<Ligne> lignes = new ArrayList<>();
        int conflits = 0;
        for (Ressource ressource : mongoTemplate.find(Query.query(criteres).with(Sort.by("type", "code")), Ressource.class)) {
            List<Case> cases = new ArrayList<>();
            for (LocalDate jour : jours) {
                Occupation occupation = occupations.getOrDefault(ressource.getId(), Map.of()).get(jour);
                Indisponibilite periode = periodes.getOrDefault(ressource.getId(), List.of()).stream()
                        .filter(candidate -> candidate.couvre(jour)).findFirst().orElse(null);
                boolean conflit = occupation != null && periode != null && IndisponibiliteService.REMPLACABLES.contains(occupation.statut());
                if (conflit) {
                    conflits++;
                }
                cases.add(new Case(jour, occupation == null ? null : occupation.tourneeId(), occupation == null ? null : occupation.numero(),
                        occupation == null ? null : occupation.statut(), periode == null ? null : periode.getId(),
                        periode == null ? null : periode.getMotif(), periode == null ? null : periode.getMotif().getLibelle(), conflit));
            }
            lignes.add(new Ligne(ressource.getId(), ressource.getCode(), ressource.getType(), ressource.getType().getLibelle(),
                    ressource.getNom(), ressource.getCapaciteKg(), ressource.getEquipeId() == null ? null : equipes.get(ressource.getEquipeId()),
                    ressource.getEtat(), ressource.getEtat().getLibelle(), cases));
        }
        return new Calendrier(du, au, jours, lignes, conflits);
    }

    /** Les dates des documents MongoDB arrivent en Date (minuit dans le fuseau du serveur, comme les convertit Spring Data). */
    private static LocalDate enDate(Object valeur) {
        if (valeur instanceof LocalDate date) {
            return date;
        }
        return ((Date) valeur).toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
    }
}
