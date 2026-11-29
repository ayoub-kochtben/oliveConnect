package tn.oliveconnect.importation;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import lombok.RequiredArgsConstructor;
import tn.oliveconnect.common.PageResultat;
import tn.oliveconnect.utilisateur.Utilisateur;
import tn.oliveconnect.utilisateur.UtilisateurRepository;

/**
 * Imports des données externes, réservés à l'administrateur.
 * GET  /api/administration/imports/sources                   état de chaque source et format attendu
 * GET  /api/administration/imports?source=&resultat=&page=    journal des imports
 * GET  /api/administration/imports/{id}                       détail d'un import (lignes refusées, effets)
 * GET  /api/administration/imports/{id}/refus                 lignes refusées en CSV
 * POST /api/administration/imports/lancer                     importer maintenant les fichiers en attente de toutes les sources
 * POST /api/administration/imports/{source}/lancer            importer maintenant une source
 * POST /api/administration/imports/{source}/verification      contrôler un fichier sans rien enregistrer
 * POST /api/administration/imports/{source}/fichier           déposer un fichier et l'importer
 */
@RestController
@RequestMapping("/api/administration/imports")
@PreAuthorize("hasRole('ADMINISTRATEUR')")
@RequiredArgsConstructor
public class AdministrationImportsController {

    private final AdministrationImportsService administrationService;
    private final ImportService importService;
    private final UtilisateurRepository utilisateurRepository;

    @GetMapping("/sources")
    public List<AdministrationImportsService.EtatSource> sources() {
        return administrationService.sources();
    }

    @GetMapping
    public PageResultat<AdministrationImportsService.ImportReponse> journal(@RequestParam(required = false) SourceImport source,
            @RequestParam(required = false) ResultatImport resultat, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int taille) {
        return administrationService.journal(source, resultat, page, taille);
    }

    @GetMapping("/{id}")
    public AdministrationImportsService.ImportReponse consulter(@PathVariable String id) {
        return administrationService.consulter(id);
    }

    @GetMapping("/{id}/refus")
    public ResponseEntity<byte[]> refus(@PathVariable String id) {
        AdministrationImportsService.ImportReponse trace = administrationService.consulter(id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"refus-" + trace.numero() + ".csv\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(administrationService.refusEnCsv(id).getBytes(StandardCharsets.UTF_8));
    }

    @PostMapping("/lancer")
    public List<AdministrationImportsService.ImportReponse> lancerTout(@AuthenticationPrincipal Jwt compte) {
        String nom = nom(compte);
        List<AdministrationImportsService.ImportReponse> resultats = new ArrayList<>();
        for (SourceImport source : SourceImport.values()) {
            importService.importer(source, nom).forEach(trace -> resultats.add(AdministrationImportsService.ImportReponse.depuis(trace)));
        }
        return resultats;
    }

    @PostMapping("/{source}/lancer")
    public List<AdministrationImportsService.ImportReponse> lancer(@AuthenticationPrincipal Jwt compte, @PathVariable SourceImport source) {
        return importService.importer(source, nom(compte)).stream().map(AdministrationImportsService.ImportReponse::depuis).toList();
    }

    @PostMapping(path = "/{source}/verification", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ImportService.Verification verifier(@PathVariable SourceImport source, @RequestPart("fichier") MultipartFile fichier)
            throws IOException {
        return importService.verifier(source, fichier.getOriginalFilename(), fichier.getBytes());
    }

    @PostMapping(path = "/{source}/fichier", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<AdministrationImportsService.ImportReponse> importerFichier(@AuthenticationPrincipal Jwt compte,
            @PathVariable SourceImport source, @RequestPart("fichier") MultipartFile fichier) throws IOException {
        ImportDonnees trace = importService.importerFichierEnvoye(source, fichier.getOriginalFilename(), fichier.getBytes(), nom(compte));
        return ResponseEntity.status(HttpStatus.CREATED).body(AdministrationImportsService.ImportReponse.depuis(trace));
    }

    private String nom(Jwt compte) {
        return utilisateurRepository.findById(compte.getSubject()).map(Utilisateur::getNomComplet).orElse("Administrateur");
    }
}
