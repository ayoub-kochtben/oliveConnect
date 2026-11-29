package tn.oliveconnect.importation;

import java.util.Optional;

import org.springframework.data.mongodb.repository.MongoRepository;

/** Accès au journal des imports. */
public interface ImportDonneesRepository extends MongoRepository<ImportDonnees, String> {

    /** Dernier import d'une source (cartes « état des sources »). */
    Optional<ImportDonnees> findFirstBySourceOrderByDebutDesc(SourceImport source);
}
