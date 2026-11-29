package tn.oliveconnect.importation;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.EnumMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import tn.oliveconnect.configuration.OliveConnectProperties;
import tn.oliveconnect.parametres.FrequenceImport;
import tn.oliveconnect.parametres.ParametresService;

/**
 * Lance les imports automatiquement (décision 9 : planificateur dynamique). Pour chaque source, la prochaine exécution
 * est recalculée après chaque import à partir de la fréquence lue dans les paramètres : une fréquence changée par
 * l'administrateur s'applique sans redémarrer le serveur. « Chaque jour » = à 2 h du matin (heure de Tunis).
 * Le premier passage a lieu une minute après le démarrage. Désactivé dans les tests (planification-active: false).
 */
@Component
@RequiredArgsConstructor
public class PlanificateurImports implements SchedulingConfigurer {

    private static final Logger journal = LoggerFactory.getLogger(PlanificateurImports.class);
    static final Duration PREMIER_PASSAGE = Duration.ofMinutes(1);

    private final ImportService importService;
    private final ParametresService parametresService;
    private final OliveConnectProperties proprietes;
    private final Clock horloge;
    private final Map<SourceImport, Instant> prochains = new EnumMap<>(SourceImport.class);

    @Override
    public void configureTasks(ScheduledTaskRegistrar registre) {
        if (!proprietes.imports().planificationActive()) {
            journal.info("Imports automatiques désactivés (oliveconnect.imports.planification-active = false)");
            return;
        }
        for (SourceImport source : SourceImport.values()) {
            registre.addTriggerTask(() -> lancer(source), contexte -> {
                Instant prochain = contexte.lastCompletion() == null ? horloge.instant().plus(PREMIER_PASSAGE)
                        : prochaine(source.frequence(parametresService.actuels().imports()), contexte.lastCompletion());
                synchronized (prochains) {
                    prochains.put(source, prochain);
                }
                return prochain;
            });
        }
    }

    private void lancer(SourceImport source) {
        try {
            importService.importer(source, null);
        } catch (RuntimeException erreur) {
            journal.error("Import automatique {} interrompu", source, erreur);
        }
    }

    /** Prochain passage prévu pour une source (null si les imports automatiques sont désactivés). */
    public Instant prochain(SourceImport source) {
        synchronized (prochains) {
            return prochains.get(source);
        }
    }

    /** Prochaine exécution après la précédente : intervalle de la fréquence, ou 2 h du matin pour « chaque jour ». */
    Instant prochaine(FrequenceImport frequence, Instant precedente) {
        if (frequence == FrequenceImport.CHAQUE_JOUR) {
            ZonedDateTime apres = precedente.atZone(horloge.getZone());
            ZonedDateTime deuxHeures = apres.toLocalDate().atTime(LocalTime.of(2, 0)).atZone(horloge.getZone());
            return (deuxHeures.isAfter(apres) ? deuxHeures : deuxHeures.plusDays(1)).toInstant();
        }
        return precedente.plus(frequence.getIntervalle());
    }
}
