package tn.oliveconnect.supervision;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.boot.micrometer.metrics.test.autoconfigure.AutoConfigureMetrics;

import tn.oliveconnect.TestAvecComptes;

/**
 * Mesures lues par Prometheus (docs/07-plan-deploiement.md, étapes 1 et 12) : /actuator/prometheus répond sans jeton,
 * au format texte de Prometheus, avec les mesures de la JVM et des requêtes HTTP ; les autres points techniques
 * d'Actuator restent fermés.
 */
@AutoConfigureMetrics
class MesuresPrometheusTest extends TestAvecComptes {

    @Test
    void les_mesures_prometheus_sont_lisibles_sans_jeton() throws Exception {
        // Une requête préalable, pour que la mesure des requêtes HTTP existe
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());

        mockMvc.perform(get("/actuator/prometheus"))
                .andExpect(status().isOk())
                .andExpect(content().string(containsString("jvm_memory_used_bytes")))
                .andExpect(content().string(containsString("http_server_requests_seconds")))
                // Histogramme publié : Grafana calcule le 95e centile des temps de réponse (étape 12)
                .andExpect(content().string(containsString("http_server_requests_seconds_bucket")));
    }

    @Test
    void les_autres_points_techniques_ne_sont_pas_exposes() throws Exception {
        // Non exposés : Spring les traite comme des adresses inconnues, donc protégées (401 sans jeton)
        mockMvc.perform(get("/actuator/env")).andExpect(status().isUnauthorized());
        mockMvc.perform(get("/actuator/heapdump")).andExpect(status().isUnauthorized());
    }
}
