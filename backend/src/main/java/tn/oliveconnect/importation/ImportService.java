package tn.oliveconnect.importation;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import tn.oliveconnect.common.exception.ErreurMetierException;
import tn.oliveconnect.compteur.CompteurService;
import tn.oliveconnect.configuration.OliveConnectProperties;
import tn.oliveconnect.notification.CategorieNotification;
import tn.oliveconnect.notification.NotificationService;
import tn.oliveconnect.notification.NouvelleNotification;
import tn.oliveconnect.utilisateur.Role;

/**
 * Imports des données externes simulées (cas « importer les données externes », exigence III.2 de l'énoncé) :
 * les fichiers déposés dans le dossier de chaque source sont lus, contrôlés ligne par ligne, enregistrés, puis archivés,
 * et chaque fichier laisse une trace dans le journal « imports ».
 *
 * Règles :
 * - une ligne refusée n'est jamais enregistrée en partie ; les lignes valides d'un fichier sont gardées (« partiel ») ;
 * - un fichier illisible, aux entêtes inattendus ou sans aucune ligne conforme est « refusé » : rien n'est enregistré ;
 * - deux imports d'une même source ne tournent jamais en même temps ;
 * - un fichier traité est déplacé dans « archive » (il n'est jamais lu deux fois) ;
 * - un import partiel ou refusé prévient les administrateurs.
 */
@Service
public class ImportService {

    private static final Logger journal = LoggerFactory.getLogger(ImportService.class);
    private static final DateTimeFormatter HORODATAGE = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").withZone(ZoneId.of("Africa/Tunis"));
    /** Taille maximale d'un fichier importé : 5 Mo. */
    static final long TAILLE_MAXIMUM = 5L * 1024 * 1024;

    private final Map<SourceImport, TraitementImport<?>> traitements = new EnumMap<>(SourceImport.class);
    private final Map<SourceImport, ReentrantLock> verrous = new EnumMap<>(SourceImport.class);
    private final ImportDonneesRepository journalRepository;
    private final CompteurService compteurService;
    private final NotificationService notificationService;
    private final Path dossier;
    private final Clock horloge;

    public ImportService(List<TraitementImport<?>> traitements, ImportDonneesRepository journalRepository, CompteurService compteurService,
            NotificationService notificationService, OliveConnectProperties proprietes, Clock horloge) {
        traitements.forEach(traitement -> this.traitements.put(traitement.source(), traitement));
        for (SourceImport source : SourceImport.values()) {
            verrous.put(source, new ReentrantLock());
        }
        this.journalRepository = journalRepository;
        this.compteurService = compteurService;
        this.notificationService = notificationService;
        this.dossier = Path.of(proprietes.imports().dossier()).toAbsolutePath().normalize();
        this.horloge = horloge;
    }

    /** Résultat du contrôle d'un fichier sans rien enregistrer (« vérifier sans enregistrer »). */
    public record Verification(String fichier, String raisonRefusFichier, int lignesLues, int lignesAcceptees, int lignesRefusees,
            List<ImportDonnees.LigneRefusee> refus) {
    }

    // --- Lancement ---

    /**
     * Importe tous les fichiers en attente d'une source.
     *
     * @param lancePar nom de la personne qui lance l'import, ou null pour le planificateur
     * @return un journal par fichier ; quand rien n'est en attente, un journal « aucun fichier » si l'import est lancé à la main
     */
    public List<ImportDonnees> importer(SourceImport source, String lancePar) {
        ReentrantLock verrou = verrous.get(source);
        if (!verrou.tryLock()) {
            if (lancePar == null) {
                return List.of();
            }
            throw new ErreurMetierException(HttpStatus.CONFLICT, "IMPORT_EN_COURS",
                    "Un import « " + source.getLibelle() + " » est déjà en cours. Réessayez dans un instant.");
        }
        try {
            List<Path> fichiers = enAttente(source);
            if (fichiers.isEmpty()) {
                return lancePar == null ? List.of() : List.of(journalRepository.save(aucunFichier(source, lancePar)));
            }
            List<ImportDonnees> resultats = new ArrayList<>();
            for (Path fichier : fichiers) {
                resultats.add(traiterFichier(source, fichier, lancePar));
            }
            return resultats;
        } finally {
            verrou.unlock();
        }
    }

    /** Contrôle un fichier envoyé par l'administrateur, sans rien écrire. */
    public Verification verifier(SourceImport source, String nomFichier, byte[] contenu) {
        String nom = nomValide(source, nomFichier);
        Analyse<?> analyse = traitement(source).analyser(nom, contenu);
        return new Verification(nom, analyse.raisonRefusFichier(), analyse.lignesLues(), analyse.lignes().size(), analyse.refus().size(),
                analyse.refus().stream().limit(ImportDonnees.REFUS_GARDES).toList());
    }

    /** Dépose un fichier envoyé par l'administrateur dans le dossier de sa source, puis l'importe aussitôt. */
    public ImportDonnees importerFichierEnvoye(SourceImport source, String nomFichier, byte[] contenu, String lancePar) {
        String nom = nomValide(source, nomFichier);
        if (contenu.length > TAILLE_MAXIMUM) {
            throw new ErreurMetierException(HttpStatus.BAD_REQUEST, "FICHIER_TROP_GROS", "Un fichier importé fait 5 Mo au plus.");
        }
        ReentrantLock verrou = verrous.get(source);
        if (!verrou.tryLock()) {
            throw new ErreurMetierException(HttpStatus.CONFLICT, "IMPORT_EN_COURS",
                    "Un import « " + source.getLibelle() + " » est déjà en cours. Réessayez dans un instant.");
        }
        try {
            Path dossierSource = dossierDe(source);
            Files.createDirectories(dossierSource);
            Path fichier = dossierSource.resolve(nom);
            Files.write(fichier, contenu);
            return traiterFichier(source, fichier, lancePar);
        } catch (IOException erreur) {
            throw new UncheckedIOException(erreur);
        } finally {
            verrou.unlock();
        }
    }

    /** Fichiers en attente d'une source (hors archive), par ordre alphabétique : les plus anciens d'abord. */
    public List<Path> enAttente(SourceImport source) {
        Path dossierSource = dossierDe(source);
        if (!Files.isDirectory(dossierSource)) {
            return List.of();
        }
        try (Stream<Path> fichiers = Files.list(dossierSource)) {
            return fichiers.filter(Files::isRegularFile).filter(fichier -> source.accepte(fichier.getFileName().toString()))
                    .sorted().toList();
        } catch (IOException erreur) {
            journal.warn("Lecture impossible du dossier d'import {} : {}", dossierSource, erreur.getMessage());
            return List.of();
        }
    }

    Path dossierDe(SourceImport source) {
        return dossier.resolve(source.getDossier());
    }

    // --- Traitement d'un fichier ---

    private ImportDonnees traiterFichier(SourceImport source, Path fichier, String lancePar) {
        Instant debut = horloge.instant();
        String nom = fichier.getFileName().toString();
        ImportDonnees trace = new ImportDonnees();
        trace.setNumero(compteurService.prochainCode("IMPORT", "IMP-%04d"));
        trace.setSource(source);
        trace.setFichier(nom);
        trace.setDebut(debut);
        trace.setLancePar(lancePar);
        try {
            byte[] contenu = Files.size(fichier) > TAILLE_MAXIMUM ? null : Files.readAllBytes(fichier);
            if (contenu == null) {
                refuser(trace, "Fichier de plus de 5 Mo.");
            } else {
                traiter(traitement(source), nom, contenu, trace);
            }
        } catch (IOException | RuntimeException erreur) {
            journal.error("Import {} du fichier {} interrompu", trace.getNumero(), nom, erreur);
            refuser(trace, "Erreur pendant le traitement : le fichier est archivé, corrigez-le puis déposez-le de nouveau.");
            trace.setEffets(List.of());
        }
        trace.setArchive(archiver(source, fichier));
        trace.setDureeMillisecondes(horloge.millis() - debut.toEpochMilli());
        ImportDonnees enregistree = journalRepository.save(trace);
        journal.info("Import {} ({}, {}) : {} — {} acceptée(s), {} refusée(s)", enregistree.getNumero(), source, nom,
                enregistree.getResultat(), enregistree.getLignesAcceptees(), enregistree.getLignesRefusees());
        if (enregistree.getResultat() == ResultatImport.PARTIEL || enregistree.getResultat() == ResultatImport.FICHIER_REFUSE) {
            notificationService.notifierRole(Role.ADMINISTRATEUR, NouvelleNotification.simple(CategorieNotification.COMPTE,
                    "Import " + enregistree.getResultat().getLibelle().toLowerCase() + " · " + source.getLibelle(),
                    enregistree.getNumero() + " · " + nom + " : " + enregistree.getLignesRefusees() + " ligne(s) refusée(s)"
                            + (enregistree.getRaisonRefusFichier() == null ? "" : " · " + enregistree.getRaisonRefusFichier()),
                    "/administration/imports"));
        }
        return enregistree;
    }

    private <T> void traiter(TraitementImport<T> traitement, String nom, byte[] contenu, ImportDonnees trace) {
        Analyse<T> analyse = traitement.analyser(nom, contenu);
        if (!analyse.fichierAccepte()) {
            refuser(trace, analyse.raisonRefusFichier());
            return;
        }
        trace.setLignesLues(analyse.lignesLues());
        trace.setLignesAcceptees(analyse.lignes().size());
        trace.setLignesRefusees(analyse.refus().size());
        trace.setRefus(new ArrayList<>(analyse.refus().stream().limit(ImportDonnees.REFUS_GARDES).toList()));
        if (analyse.lignes().isEmpty()) {
            trace.setResultat(ResultatImport.FICHIER_REFUSE);
            trace.setRaisonRefusFichier(analyse.lignesLues() == 0 ? "Aucune ligne de données." : "Aucune ligne conforme.");
            return;
        }
        trace.setEffets(new ArrayList<>(traitement.enregistrer(nom, analyse.lignes(), trace.getNumero())));
        trace.setResultat(analyse.refus().isEmpty() ? ResultatImport.REUSSI : ResultatImport.PARTIEL);
    }

    private static void refuser(ImportDonnees trace, String raison) {
        trace.setResultat(ResultatImport.FICHIER_REFUSE);
        trace.setRaisonRefusFichier(raison);
    }

    private ImportDonnees aucunFichier(SourceImport source, String lancePar) {
        ImportDonnees trace = new ImportDonnees();
        trace.setNumero(compteurService.prochainCode("IMPORT", "IMP-%04d"));
        trace.setSource(source);
        trace.setDebut(horloge.instant());
        trace.setResultat(ResultatImport.AUCUN_FICHIER);
        trace.setLancePar(lancePar);
        return trace;
    }

    /** Déplace le fichier dans « archive », avec l'heure de traitement dans son nom. */
    private String archiver(SourceImport source, Path fichier) {
        try {
            Path archive = dossierDe(source).resolve("archive");
            Files.createDirectories(archive);
            Path destination = archive.resolve(HORODATAGE.format(horloge.instant()) + "_" + fichier.getFileName());
            Files.move(fichier, destination, StandardCopyOption.REPLACE_EXISTING);
            return dossier.relativize(destination).toString().replace('\\', '/');
        } catch (IOException erreur) {
            journal.warn("Archivage impossible de {} : {}", fichier, erreur.getMessage());
            return null;
        }
    }

    // --- Outils ---

    @SuppressWarnings("unchecked")
    private <T> TraitementImport<T> traitement(SourceImport source) {
        return (TraitementImport<T>) traitements.get(source);
    }

    /** Nom de fichier sûr (aucun chemin, caractères simples) et accepté par la source. */
    private static String nomValide(SourceImport source, String nomFichier) {
        String nom = nomFichier == null ? "" : Path.of(nomFichier.replace('\\', '/')).getFileName().toString();
        if (!nom.matches("[A-Za-z0-9_.-]{1,80}") || !source.accepte(nom)) {
            throw new ErreurMetierException(HttpStatus.BAD_REQUEST, "FICHIER_INATTENDU", "Nom de fichier inattendu pour la source « "
                    + source.getLibelle() + " » : " + String.join(", ", source.getFichiersAttendus()) + ".", Map.of("fichier",
                    "Fichiers attendus : " + String.join(", ", source.getFichiersAttendus())));
        }
        return nom;
    }
}
