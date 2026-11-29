package tn.oliveconnect.importation;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Journal d'un import de fichier externe : ce qui a été lu, accepté, refusé (avec la raison), et ses effets.
 * Collection MongoDB : « imports ». Numéro lisible IMP-0001.
 * - Index (source, début) : journal filtré par source, du plus récent au plus ancien.
 * - Index TTL de 180 jours sur la date : le journal se vide de lui-même (les relevés, eux, restent).
 * - Les lignes refusées sont rangées dans le journal (200 au plus, les suivantes sont seulement comptées).
 */
@Document(collection = "imports")
@CompoundIndex(name = "source_debut", def = "{'source': 1, 'debut': -1}")
@Getter
@Setter
@NoArgsConstructor
public class ImportDonnees {

    /** Nombre maximal de lignes refusées gardées dans le journal. */
    public static final int REFUS_GARDES = 200;

    @Id
    private String id;

    @Indexed(unique = true)
    private String numero;

    private SourceImport source;
    private String fichier;

    @Indexed(name = "debut_ttl", expireAfter = "180d")
    private Instant debut;
    private long dureeMillisecondes;

    private ResultatImport resultat;
    private int lignesLues;
    private int lignesAcceptees;
    private int lignesRefusees;

    /** Raison du refus d'un fichier entier (entêtes, JSON illisible…). */
    private String raisonRefusFichier;

    private List<LigneRefusee> refus = new ArrayList<>();

    /** Ce que l'import a changé, en phrases courtes (relevés ajoutés, vergers mis à jour, alertes créées…). */
    private List<String> effets = new ArrayList<>();

    /** Nom de la personne qui a lancé l'import, vide quand c'est le planificateur. */
    private String lancePar;

    /** Fichier archivé après traitement. */
    private String archive;

    /** Une ligne refusée par le contrôle de conformité. */
    public record LigneRefusee(int ligne, String champ, String valeur, String raison) {
    }
}
