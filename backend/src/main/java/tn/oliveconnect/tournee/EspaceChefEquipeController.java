package tn.oliveconnect.tournee;

import java.util.List;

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

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import tn.oliveconnect.common.exception.ErreurMetierException;
import tn.oliveconnect.utilisateur.Utilisateur;
import tn.oliveconnect.utilisateur.UtilisateurRepository;

/**
 * Espace du chef d'équipe de récolte. Il n'agit que sur ses tournées ; l'administrateur peut agir sur toutes.
 * GET  /api/chef-equipe/tournees?periode=AUJOURDHUI|A_VENIR|TERMINEES   mes tournées
 * GET  /api/chef-equipe/tournees/{id}                                    fiche d'une tournée
 * GET  /api/chef-equipe/tournees/{id}/etapes/{ordre}/verger              fiche d'un verger de la tournée
 * POST /api/chef-equipe/tournees/{id}/demarrer                           départ (ressources contrôlées, ouvriers présents)
 * PUT  /api/chef-equipe/tournees/{id}/etapes/{ordre}                     quantité récoltée, avancement, état du verger
 * POST /api/chef-equipe/tournees/{id}/etapes/{ordre}/retirer             retirer un verger (motif)
 * POST /api/chef-equipe/tournees/{id}/problemes                          signaler un problème sur le terrain
 * POST /api/chef-equipe/tournees/{id}/livrer                             départ vers le pressoir
 */
@RestController
@RequestMapping("/api/chef-equipe")
@PreAuthorize("hasAnyRole('CHEF_EQUIPE', 'ADMINISTRATEUR')")
@RequiredArgsConstructor
public class EspaceChefEquipeController {

    private final EspaceChefEquipeService service;
    private final UtilisateurRepository utilisateurRepository;

    public record RetraitRequete(
            @NotBlank(message = "Indiquez pourquoi ce verger est retiré.")
            @Size(max = 300, message = "300 caractères au maximum.")
            String motif) {
    }

    @GetMapping("/tournees")
    public List<TourneeReponse> mesTournees(@AuthenticationPrincipal Jwt compte,
            @RequestParam(defaultValue = "AUJOURDHUI") EspaceChefEquipeService.Periode periode) {
        return service.mesTournees(compte(compte), periode);
    }

    @GetMapping("/tournees/{id}")
    public TourneeReponse consulter(@AuthenticationPrincipal Jwt compte, @PathVariable String id) {
        return service.consulter(id, compte(compte));
    }

    @GetMapping("/tournees/{id}/etapes/{ordre}/verger")
    public EspaceChefEquipeService.FicheVerger ficheVerger(@AuthenticationPrincipal Jwt compte, @PathVariable String id,
            @PathVariable int ordre) {
        return service.ficheVerger(id, ordre, compte(compte));
    }

    @PostMapping("/tournees/{id}/demarrer")
    public TourneeReponse demarrer(@AuthenticationPrincipal Jwt compte, @PathVariable String id,
            @RequestBody(required = false) EspaceChefEquipeService.DepartRequete requete) {
        return service.demarrer(id, requete, compte(compte));
    }

    @PutMapping("/tournees/{id}/etapes/{ordre}")
    public TourneeReponse saisir(@AuthenticationPrincipal Jwt compte, @PathVariable String id, @PathVariable int ordre,
            @RequestBody EspaceChefEquipeService.SaisieRequete requete) {
        return service.saisir(id, ordre, requete, compte(compte));
    }

    @PostMapping("/tournees/{id}/etapes/{ordre}/retirer")
    public TourneeReponse retirer(@AuthenticationPrincipal Jwt compte, @PathVariable String id, @PathVariable int ordre,
            @Valid @RequestBody RetraitRequete requete) {
        return service.retirerVerger(id, ordre, requete.motif(), compte(compte));
    }

    @PostMapping("/tournees/{id}/problemes")
    @ResponseStatus(HttpStatus.CREATED)
    public TourneeReponse signaler(@AuthenticationPrincipal Jwt compte, @PathVariable String id,
            @RequestBody EspaceChefEquipeService.ProblemeRequete requete) {
        return service.signalerProbleme(id, requete, compte(compte));
    }

    @PostMapping("/tournees/{id}/livrer")
    public TourneeReponse livrer(@AuthenticationPrincipal Jwt compte, @PathVariable String id) {
        return service.livrer(id, compte(compte));
    }

    private Utilisateur compte(Jwt jeton) {
        return utilisateurRepository.findById(jeton.getSubject()).orElseThrow(() ->
                new ErreurMetierException(HttpStatus.UNAUTHORIZED, "COMPTE_INTROUVABLE", "Ce compte n'existe plus."));
    }
}
