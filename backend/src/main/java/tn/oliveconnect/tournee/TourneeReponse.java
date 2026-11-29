package tn.oliveconnect.tournee;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * Une tournée telle qu'affichée (responsable de collecte, chef d'équipe, logistique), avec ses totaux,
 * ce qui a été saisi sur le terrain et son historique.
 */
public record TourneeReponse(
        String id,
        String numero,
        LocalDate date,
        StatutTournee statut,
        String libelleStatut,
        String chefEquipeId,
        String nomChefEquipe,
        String pressoirId,
        String nomPressoir,
        List<Tournee.Etape> etapes,
        List<Tournee.Affectation> affectations,
        int quantiteEstimeeKg,
        int quantiteRecolteeKg,
        int avancementPourcent,
        int capaciteBennesKg,
        String commentaire,
        String motifAnnulation,
        boolean annulable,
        Instant dateCreation,
        Instant dateDepart,
        Instant dateLivraison,
        String commentaireDepart,
        List<Tournee.ControleDepart> controlesDepart,
        List<Tournee.PresenceEquipe> presences,
        List<ProblemeReponse> problemes,
        List<Tournee.Remplacement> remplacements,
        List<Etape> historique) {

    /** Un changement d'état, en toutes lettres. */
    public record Etape(String libelleNouveau, Instant date, String commentaire) {
    }

    /** Un problème signalé, avec le libellé de son type. */
    public record ProblemeReponse(String identifiant, TypeProbleme type, String libelleType, String codeRessource,
            String nomVerger, String description, Instant date, String nomAuteur, boolean traite, String nomTraitePar,
            String reponse) {

        static ProblemeReponse depuis(Tournee.Probleme probleme) {
            return new ProblemeReponse(probleme.identifiant(), probleme.type(), probleme.type().getLibelle(),
                    probleme.codeRessource(), probleme.nomVerger(), probleme.description(), probleme.date(),
                    probleme.nomAuteur(), probleme.traite(), probleme.nomTraitePar(), probleme.reponse());
        }
    }

    public static TourneeReponse depuis(Tournee tournee) {
        return new TourneeReponse(tournee.getId(), tournee.getNumero(), tournee.getDate(), tournee.getStatut(),
                tournee.getStatut().getLibelle(), tournee.getChefEquipeId(), tournee.getNomChefEquipe(),
                tournee.getPressoirId(), tournee.getNomPressoir(), tournee.getEtapes(), tournee.getAffectations(),
                tournee.quantiteEstimeeKg(), tournee.quantiteRecolteeKg(), tournee.avancementPourcent(),
                tournee.capaciteBennesKg(), tournee.getCommentaire(), tournee.getMotifAnnulation(),
                tournee.getStatut() == StatutTournee.PLANIFIEE, tournee.getDateCreation(), tournee.getDateDepart(),
                tournee.getDateLivraison(), tournee.getCommentaireDepart(), tournee.getControlesDepart(),
                tournee.getPresences(), tournee.getProblemes().stream().map(ProblemeReponse::depuis).toList(),
                tournee.getRemplacements(),
                tournee.getHistorique().stream()
                        .map(changement -> new Etape(changement.nouveau().getLibelle(), changement.date(), changement.commentaire()))
                        .toList());
    }
}
