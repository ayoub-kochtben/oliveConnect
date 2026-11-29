package tn.oliveconnect.logistique;

import java.time.Instant;
import java.time.LocalDate;

import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.Version;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Commande de matériel (filets, vibreurs, caisses…) ou de révision, suivie par le responsable logistique.
 * Collection MongoDB : « approvisionnements ». Numéro lisible AP-0001 (collection des compteurs).
 * Quand la commande est reçue, sa quantité s'ajoute au stock du matériel (champ « quantite » de la ressource).
 * Index (statut, date de demande) : liste des commandes par état.
 */
@Document(collection = "approvisionnements")
@CompoundIndex(name = "statut_date", def = "{'statut': 1, 'dateDemande': -1}")
@Getter
@Setter
@NoArgsConstructor
public class Approvisionnement {

    @Id
    private String id;

    @Version
    private Long version;

    @Indexed(unique = true)
    private String numero;

    /** Matériel dont le stock augmente à la réception (vide pour une prestation : révision…). */
    private String materielId;
    private String codeMateriel;

    private String designation;
    private int quantite;
    private String fournisseur;

    private StatutApprovisionnement statut;
    private LocalDate dateDemande;
    private LocalDate dateLivraisonPrevue;
    private LocalDate dateReception;

    private String auteurId;
    private String nomAuteur;
    private Instant dateModification;
}
