package tn.oliveconnect.importation;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.TimeSeries;
import org.springframework.data.mongodb.core.timeseries.Granularity;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tn.oliveconnect.utilisateur.Delegation;

/**
 * Relevé météo d'une délégation, fourni par le service météo simulé.
 * Collection MongoDB « releves_meteo » de type série temporelle : temps = date, métadonnée = délégation.
 */
@Document(collection = "releves_meteo")
@TimeSeries(timeField = "date", metaField = "delegation", granularity = Granularity.HOURS)
@Getter
@Setter
@NoArgsConstructor
public class ReleveMeteo {

    @Id
    private String id;

    private Instant date;
    private Delegation delegation;
    private double temperature;
    private double pluieMm;
    private int humidite;
    private double ventKmh;
    private String numeroImport;
}
