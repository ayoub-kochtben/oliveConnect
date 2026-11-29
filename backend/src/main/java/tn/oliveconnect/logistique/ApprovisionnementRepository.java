package tn.oliveconnect.logistique;

import java.util.Collection;
import java.util.List;

import org.springframework.data.mongodb.repository.MongoRepository;

/** Accès aux commandes de matériel. */
public interface ApprovisionnementRepository extends MongoRepository<Approvisionnement, String> {

    List<Approvisionnement> findAllByOrderByDateDemandeDescNumeroDesc();

    long countByStatutIn(Collection<StatutApprovisionnement> statuts);
}
