package tn.oliveconnect.logistique;

import java.time.LocalDate;
import java.util.List;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;
import tn.oliveconnect.common.exception.ErreurMetierException;
import tn.oliveconnect.ressource.TypeRessource;
import tn.oliveconnect.tournee.TourneeReponse;
import tn.oliveconnect.utilisateur.Utilisateur;
import tn.oliveconnect.utilisateur.UtilisateurRepository;

/**
 * Espace du responsable logistique (l'administrateur peut aussi tout faire). Les ressources et les équipes restent
 * gérées par /api/ressources et /api/equipes.
 * GET  /api/logistique/accueil                                         chiffres du jour, à traiter, charge des 3 jours
 * GET  /api/logistique/calendrier?du=&au=&type=                        ressources × jours (tournées, indisponibilités, conflits)
 * GET  /api/logistique/indisponibilites                                périodes en cours ou à venir
 * POST /api/logistique/indisponibilites/verification                   contrôle pendant la saisie (erreurs, tournées concernées)
 * POST /api/logistique/indisponibilites                                déclarer une période
 * POST /api/logistique/indisponibilites/{id}/annuler                   annuler une période
 * GET  /api/logistique/tournees/{id}/remplacements/options?ressourceId= ressources qui peuvent la remplacer ce jour-là
 * POST /api/logistique/tournees/{id}/remplacements                     remplacer une ressource
 * POST /api/logistique/tournees/{id}/problemes/{identifiant}/traiter   traiter un problème signalé par le chef d'équipe
 * GET  /api/logistique/approvisionnements                              commandes
 * GET  /api/logistique/stocks                                          stock du matériel et seuils
 * PUT  /api/logistique/stocks/{id}/seuil                               changer le seuil d'un matériel
 * POST /api/logistique/approvisionnements                              nouvelle commande
 * POST /api/logistique/approvisionnements/{id}/commander|recevoir|annuler
 */
@RestController
@RequestMapping("/api/logistique")
@PreAuthorize("hasAnyRole('RESPONSABLE_LOGISTIQUE', 'ADMINISTRATEUR')")
@RequiredArgsConstructor
public class LogistiqueController {

    private final AccueilLogistiqueService accueilService;
    private final CalendrierService calendrierService;
    private final IndisponibiliteService indisponibiliteService;
    private final RemplacementService remplacementService;
    private final ApprovisionnementService approvisionnementService;
    private final UtilisateurRepository utilisateurRepository;

    public record SeuilRequete(Integer seuilStock) {
    }

    public record CommanderRequete(@DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate dateLivraisonPrevue) {
    }

    @GetMapping("/accueil")
    public AccueilLogistiqueService.Accueil accueil() {
        return accueilService.accueil();
    }

    @GetMapping("/calendrier")
    public CalendrierService.Calendrier calendrier(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate du,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate au, @RequestParam(required = false) TypeRessource type) {
        return calendrierService.calendrier(du, au, type);
    }

    // --- Indisponibilités ---

    @GetMapping("/indisponibilites")
    public List<IndisponibiliteService.IndisponibiliteReponse> indisponibilites() {
        return indisponibiliteService.aVenir();
    }

    @PostMapping("/indisponibilites/verification")
    public IndisponibiliteService.Verification verifier(@RequestBody IndisponibiliteService.IndisponibiliteRequete requete) {
        return indisponibiliteService.verifier(requete);
    }

    @PostMapping("/indisponibilites")
    @ResponseStatus(HttpStatus.CREATED)
    public IndisponibiliteService.IndisponibiliteReponse declarer(@AuthenticationPrincipal Jwt compte,
            @RequestBody IndisponibiliteService.IndisponibiliteRequete requete) {
        return indisponibiliteService.creer(requete, compte(compte));
    }

    @PostMapping("/indisponibilites/{id}/annuler")
    public IndisponibiliteService.IndisponibiliteReponse annulerIndisponibilite(@PathVariable String id) {
        return indisponibiliteService.annuler(id);
    }

    // --- Tournées : remplacement et problèmes ---

    @GetMapping("/tournees/{id}/remplacements/options")
    public RemplacementService.Options optionsRemplacement(@PathVariable String id, @RequestParam String ressourceId) {
        return remplacementService.options(id, ressourceId);
    }

    @PostMapping("/tournees/{id}/remplacements")
    public TourneeReponse remplacer(@AuthenticationPrincipal Jwt compte, @PathVariable String id,
            @RequestBody RemplacementService.RemplacementRequete requete) {
        return remplacementService.remplacer(id, requete, compte(compte));
    }

    @PostMapping("/tournees/{id}/problemes/{identifiant}/traiter")
    public TourneeReponse traiterProbleme(@AuthenticationPrincipal Jwt compte, @PathVariable String id,
            @PathVariable String identifiant, @RequestBody RemplacementService.TraitementRequete requete) {
        return remplacementService.traiterProbleme(id, identifiant, requete, compte(compte));
    }

    // --- Approvisionnements ---

    @GetMapping("/approvisionnements")
    public List<ApprovisionnementService.CommandeReponse> commandes() {
        return approvisionnementService.commandes();
    }

    @GetMapping("/stocks")
    public List<ApprovisionnementService.Stock> stocks() {
        return approvisionnementService.stocks();
    }

    @PutMapping("/stocks/{id}/seuil")
    public ApprovisionnementService.Stock changerSeuil(@PathVariable String id, @RequestBody SeuilRequete requete) {
        return approvisionnementService.changerSeuil(id, requete.seuilStock());
    }

    @PostMapping("/approvisionnements")
    @ResponseStatus(HttpStatus.CREATED)
    public ApprovisionnementService.CommandeReponse commander(@AuthenticationPrincipal Jwt compte,
            @RequestBody ApprovisionnementService.CommandeRequete requete) {
        return approvisionnementService.creer(requete, compte(compte));
    }

    @PostMapping("/approvisionnements/{id}/commander")
    public ApprovisionnementService.CommandeReponse passerCommande(@PathVariable String id,
            @RequestBody(required = false) CommanderRequete requete) {
        return approvisionnementService.commander(id, requete == null ? null : requete.dateLivraisonPrevue());
    }

    @PostMapping("/approvisionnements/{id}/recevoir")
    public ApprovisionnementService.CommandeReponse recevoir(@PathVariable String id) {
        return approvisionnementService.recevoir(id);
    }

    @PostMapping("/approvisionnements/{id}/annuler")
    public ApprovisionnementService.CommandeReponse annulerCommande(@PathVariable String id) {
        return approvisionnementService.annuler(id);
    }

    private Utilisateur compte(Jwt jeton) {
        return utilisateurRepository.findById(jeton.getSubject()).orElseThrow(() ->
                new ErreurMetierException(HttpStatus.UNAUTHORIZED, "COMPTE_INTROUVABLE", "Ce compte n'existe plus."));
    }
}
