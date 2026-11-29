package tn.oliveconnect.importation;

import java.time.Instant;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.TimeSeries;
import org.springframework.data.mongodb.core.timeseries.Granularity;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Relevé d'un capteur de maturité sur un verger.
 * Collection MongoDB « releves_maturite » de type série temporelle (module « bases de données massives ») :
 * temps = date du relevé, métadonnée = verger ; MongoDB regroupe les relevés d'un même verger et les compresse.
 */
@Document(collection = "releves_maturite")
@TimeSeries(timeField = "date", metaField = "vergerId", granularity = Granularity.HOURS)
@Getter
@Setter
@NoArgsConstructor
public class ReleveMaturite {

    @Id
    private String id;

    private Instant date;
    private String vergerId;
    private String codeVerger;

    /** Indice de maturité de 0 à 100 %. */
    private int indice;
    private String capteur;
    private String numeroImport;
}
