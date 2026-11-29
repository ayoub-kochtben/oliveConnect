package tn.oliveconnect.importation;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/**
 * Crée au démarrage les collections de relevés en séries temporelles (« releves_maturite », « releves_meteo ») si elles
 * n'existent pas encore. Une collection créée par un simple enregistrement serait une collection ordinaire : il faut la
 * déclarer explicitement comme série temporelle (annotation @TimeSeries des classes ReleveMaturite et ReleveMeteo).
 */
@Component
@Order(1)
@RequiredArgsConstructor
public class CreationSeriesTemporelles implements ApplicationRunner {

    private static final Logger journal = LoggerFactory.getLogger(CreationSeriesTemporelles.class);

    private final MongoTemplate mongoTemplate;

    @Override
    public void run(ApplicationArguments arguments) {
        for (Class<?> releves : new Class<?>[] { ReleveMaturite.class, ReleveMeteo.class }) {
            if (!mongoTemplate.collectionExists(releves)) {
                mongoTemplate.createCollection(releves);
                journal.info("Collection en série temporelle créée : {}", mongoTemplate.getCollectionName(releves));
            }
        }
    }
}
