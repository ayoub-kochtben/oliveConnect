package tn.oliveconnect.logistique;

import java.time.LocalDate;
import java.util.List;

import org.springframework.data.mongodb.repository.MongoRepository;

/** Accès aux périodes d'indisponibilité des ressources. */
public interface IndisponibiliteRepository extends MongoRepository<Indisponibilite, String> {

    /** Périodes non annulées d'une ressource qui touchent l'intervalle [du, au] (chevauchements). */
    List<Indisponibilite> findByRessourceIdAndAnnuleeFalseAndDebutLessThanEqualAndFinGreaterThanEqual(String ressourceId,
            LocalDate au, LocalDate du);

    /** Périodes non annulées qui touchent l'intervalle [du, au] (calendrier, ressources indisponibles un jour). */
    List<Indisponibilite> findByAnnuleeFalseAndDebutLessThanEqualAndFinGreaterThanEqualOrderByDebutAsc(LocalDate au, LocalDate du);
}
