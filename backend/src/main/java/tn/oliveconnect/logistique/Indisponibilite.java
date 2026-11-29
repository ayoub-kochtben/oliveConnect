package tn.oliveconnect.logistique;

import java.time.Instant;
import java.time.LocalDate;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.CompoundIndexes;
import org.springframework.data.mongodb.core.mapping.Document;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tn.oliveconnect.ressource.TypeRessource;

/**
 * Période pendant laquelle une ressource ne peut pas être affectée à une tournée (panne, révision, congé…).
 * Collection MongoDB : « indisponibilites ».
 * - Une ressource est « disponible le jour J » si son état est « disponible » et qu'aucune période non annulée ne couvre J.
 * - Le code, le type et le nom de la ressource sont copiés pour l'affichage (calendrier, accueil).
 * - Index (ressource, début, fin) : chevauchements d'une ressource ; (début, fin) : ressources indisponibles un jour donné.
 */
@Document(collection = "indisponibilites")
@CompoundIndexes({
        @CompoundIndex(name = "ressource_periode", def = "{'ressourceId': 1, 'debut': 1, 'fin': 1}"),
        @CompoundIndex(name = "periode", def = "{'debut': 1, 'fin': 1}")
})
@Getter
@Setter
@NoArgsConstructor
public class Indisponibilite {

    @Id
    private String id;

    private String ressourceId;
    private String codeRessource;
    private TypeRessource typeRessource;
    private String nomRessource;

    /** Premier et dernier jour (inclus). */
    private LocalDate debut;
    private LocalDate fin;

    private MotifIndisponibilite motif;
    private String detail;

    private String auteurId;
    private String nomAuteur;
    private Instant dateCreation;

    /** Une période annulée n'est plus prise en compte mais reste dans l'historique. */
    private boolean annulee;

    public boolean couvre(LocalDate jour) {
        return !annulee && !jour.isBefore(debut) && !jour.isAfter(fin);
    }
}
