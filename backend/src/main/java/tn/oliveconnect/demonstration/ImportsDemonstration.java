package tn.oliveconnect.demonstration;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import tn.oliveconnect.configuration.OliveConnectProperties;
import tn.oliveconnect.importation.ImportDonneesRepository;
import tn.oliveconnect.importation.ImportService;
import tn.oliveconnect.importation.SourceImport;

/**
 * Démonstration des imports (profil « dev », seulement si le journal des imports est vide) : copie les fichiers de
 * data/exemples dans les dossiers des sources, en remplaçant {{HIER}} par la date d'hier (jj/mm/aaaa) et {{JOUR+N}}
 * par la date dans N jours (AAAA-MM-JJ), puis les importe. Le journal, les relevés, une alerte de maturité automatique
 * et des lignes refusées sont ainsi visibles dès le premier démarrage.
 */
@Component
@Profile("dev")
@Order(10)
@RequiredArgsConstructor
public class ImportsDemonstration implements ApplicationRunner {

    private static final Logger journal = LoggerFactory.getLogger(ImportsDemonstration.class);
    private static final Pattern JOUR_PLUS = Pattern.compile("\\{\\{JOUR\\+(\\d+)\\}\\}");
    private static final List<SourceImport> ORDRE = List.of(SourceImport.REFERENTIELS, SourceImport.METEO, SourceImport.MATURITE,
            SourceImport.CAPACITE_PRESSOIRS);

    private final ImportDonneesRepository journalRepository;
    private final ImportService importService;
    private final OliveConnectProperties proprietes;
    private final Clock horloge;

    @Override
    public void run(ApplicationArguments arguments) {
        Path dossier = Path.of(proprietes.imports().dossier()).toAbsolutePath().normalize();
        Path exemples = dossier.resolve("exemples");
        if (journalRepository.count() > 0 || !Files.isDirectory(exemples)) {
            return;
        }
        LocalDate aujourdhui = LocalDate.now(horloge);
        for (SourceImport source : ORDRE) {
            Path origine = exemples.resolve(source.getDossier());
            if (!Files.isDirectory(origine)) {
                continue;
            }
            try (Stream<Path> fichiers = Files.list(origine)) {
                for (Path fichier : fichiers.filter(chemin -> source.accepte(chemin.getFileName().toString())).sorted().toList()) {
                    String contenu = remplacer(Files.readString(fichier, StandardCharsets.UTF_8), aujourdhui);
                    Files.createDirectories(dossier.resolve(source.getDossier()));
                    Files.writeString(dossier.resolve(source.getDossier()).resolve(fichier.getFileName()), contenu, StandardCharsets.UTF_8);
                }
            } catch (IOException erreur) {
                journal.warn("Copie des exemples d'import impossible pour {} : {}", source, erreur.getMessage());
                continue;
            }
            importService.importer(source, null);
        }
        journal.info("Fichiers d'exemple importés : {} import(s) au journal", journalRepository.count());
    }

    static String remplacer(String contenu, LocalDate aujourdhui) {
        String resultat = contenu.replace("{{HIER}}", aujourdhui.minusDays(1).format(DateTimeFormatter.ofPattern("dd/MM/yyyy")));
        Matcher jour = JOUR_PLUS.matcher(resultat);
        StringBuilder remplace = new StringBuilder();
        while (jour.find()) {
            jour.appendReplacement(remplace, aujourdhui.plusDays(Long.parseLong(jour.group(1))).toString());
        }
        jour.appendTail(remplace);
        return remplace.toString();
    }
}
