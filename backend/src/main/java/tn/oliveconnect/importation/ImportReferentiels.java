package tn.oliveconnect.importation;

import static org.springframework.data.mongodb.core.query.Criteria.where;

import java.time.Clock;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.geo.GeoJsonPoint;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import tn.oliveconnect.compteur.CompteurService;
import tn.oliveconnect.referentiel.Pressoir;
import tn.oliveconnect.referentiel.Variete;
import tn.oliveconnect.ressource.EtatRessource;
import tn.oliveconnect.ressource.Ressource;
import tn.oliveconnect.ressource.TypeRessource;
import tn.oliveconnect.utilisateur.Delegation;
import tn.oliveconnect.verger.Verger;
import tools.jackson.databind.JsonNode;

/**
 * Import du référentiel de la coopérative (fichiers JSON du dossier « referentiels ») : varietes*.json, pressoirs*.json,
 * ressources*.json et vergers*.json. Chaque élément porte son code métier, clé de l'import (décision 6) : un code connu
 * met à jour l'élément, un code inconnu le crée (sauf les vergers, déclarés par leurs agriculteurs : seuls les vergers
 * existants sont mis à jour — superficie, nombre d'arbres, nom).
 * Règles : un élément archivé reste archivé ; le type d'une ressource ne change pas ; les compteurs de codes sont
 * avancés pour qu'un code créé ensuite dans l'application ne réutilise pas un code importé.
 */
@Component
@RequiredArgsConstructor
public class ImportReferentiels implements TraitementImport<ImportReferentiels.Ligne> {

    private static final Pattern NUMERO = Pattern.compile("(\\d+)$");

    enum Genre { VARIETE, PRESSOIR, RESSOURCE, VERGER }

    /** Un élément contrôlé, prêt à être créé ou mis à jour. */
    record Ligne(Genre genre, String code, JsonNode valeurs) {
    }

    private final MongoTemplate mongoTemplate;
    private final CompteurService compteurService;
    private final Clock horloge;

    @Override
    public SourceImport source() {
        return SourceImport.REFERENTIELS;
    }

    static Genre genre(String nomFichier) {
        String nom = nomFichier.toLowerCase(Locale.ROOT);
        if (nom.startsWith("varietes")) return Genre.VARIETE;
        if (nom.startsWith("pressoirs")) return Genre.PRESSOIR;
        if (nom.startsWith("ressources")) return Genre.RESSOURCE;
        if (nom.startsWith("vergers")) return Genre.VERGER;
        return null;
    }

    @Override
    public Analyse<Ligne> analyser(String nomFichier, byte[] contenu) {
        Genre genre = genre(nomFichier);
        if (genre == null) {
            return Analyse.fichierRefuse("Nom de fichier inattendu : varietes, pressoirs, ressources ou vergers (.json).");
        }
        LecteurFichiers.Json json = LecteurFichiers.lireJson(contenu);
        if (json.raisonRefus() != null) {
            return Analyse.fichierRefuse(json.raisonRefus());
        }
        Set<String> dejaVus = new HashSet<>();
        Analyse.Construction<Ligne> analyse = new Analyse.Construction<>();
        for (int rang = 0; rang < json.objets().size(); rang++) {
            JsonNode objet = json.objets().get(rang);
            int numero = rang + 1;
            analyse.lue();
            String code = LecteurFichiers.majuscules(LecteurFichiers.texte(objet, "code"));
            String erreur = code == null ? "code|Code obligatoire" : !dejaVus.add(code) ? "code|Code en double dans le fichier" : controler(genre, objet, code);
            if (erreur != null) {
                String[] parties = erreur.split("\\|", 2);
                analyse.refuser(numero, parties[0], parties[0].equals("code") ? code : LecteurFichiers.texte(objet, parties[0]), parties[1]);
            } else {
                analyse.accepter(new Ligne(genre, code, objet));
            }
        }
        return analyse.terminer();
    }

    /** Renvoie « champ|raison » pour la première erreur, ou null si l'élément est conforme. */
    private String controler(Genre genre, JsonNode objet, String code) {
        String nom = LecteurFichiers.texte(objet, "nom");
        switch (genre) {
            case VARIETE -> {
                if (!code.matches("VAR-\\d{2,}")) return "code|Format attendu : VAR-01";
                if (nom == null) return "nom|Nom obligatoire";
                Integer rendement = LecteurFichiers.entier(LecteurFichiers.texte(objet, "rendementMoyenKgParHectare"));
                if (rendement == null || rendement < 100 || rendement > 30_000) return "rendementMoyenKgParHectare|Entre 100 et 30 000 kg/ha";
                Integer debut = LecteurFichiers.entier(LecteurFichiers.texte(objet, "moisDebutRecolte"));
                Integer fin = LecteurFichiers.entier(LecteurFichiers.texte(objet, "moisFinRecolte"));
                if (debut == null || debut < 1 || debut > 12) return "moisDebutRecolte|Mois de 1 à 12";
                if (fin == null || fin < 1 || fin > 12) return "moisFinRecolte|Mois de 1 à 12";
            }
            case PRESSOIR -> {
                if (!code.matches("PR-\\d{2,}")) return "code|Format attendu : PR-01";
                if (nom == null) return "nom|Nom obligatoire";
                if (ImportMeteo.delegation(LecteurFichiers.texte(objet, "delegation")) == null) return "delegation|Délégation inconnue";
                String position = position(objet);
                if (position != null) return position;
                Integer capacite = LecteurFichiers.entier(LecteurFichiers.texte(objet, "capaciteJournaliereKg"));
                if (capacite == null || capacite < 0 || capacite > 1_000_000) return "capaciteJournaliereKg|Entre 0 et 1 000 000 kg";
            }
            case RESSOURCE -> {
                TypeRessource type = typeRessource(LecteurFichiers.texte(objet, "type"));
                if (type == null) return "type|TRACTEUR, BENNE, OUVRIER ou MATERIEL";
                Ressource existante = mongoTemplate.findOne(Query.query(where("code").is(code)), Ressource.class);
                if (existante != null && existante.getType() != type) return "type|Le type d'une ressource ne change pas (" + existante.getType().getLibelle() + ")";
                if (nom == null) return "nom|Nom obligatoire";
                if (type == TypeRessource.BENNE) {
                    Integer capacite = LecteurFichiers.entier(LecteurFichiers.texte(objet, "capaciteKg"));
                    if (capacite == null || capacite < 100 || capacite > 50_000) return "capaciteKg|Capacité d'une benne : 100 à 50 000 kg";
                }
                if (type == TypeRessource.MATERIEL) {
                    Integer quantite = LecteurFichiers.entier(LecteurFichiers.texte(objet, "quantite"));
                    if (quantite == null || quantite < 0) return "quantite|Quantité positive obligatoire pour un matériel";
                }
                String etat = LecteurFichiers.texte(objet, "etat");
                if (etat != null && etatRessource(etat) == null) return "etat|DISPONIBLE, EN_PANNE, EN_REVISION ou EN_CONGE";
            }
            case VERGER -> {
                if (mongoTemplate.findOne(Query.query(where("code").is(code)), Verger.class) == null) {
                    return "code|Verger inconnu : un verger est d'abord déclaré par son agriculteur";
                }
                Double superficie = LecteurFichiers.decimal(LecteurFichiers.texte(objet, "superficieHa"));
                if (superficie != null && (superficie <= 0 || superficie > 1000)) return "superficieHa|Entre 0 et 1 000 ha";
                Integer arbres = LecteurFichiers.entier(LecteurFichiers.texte(objet, "nombreArbres"));
                if (arbres != null && (arbres < 0 || arbres > 1_000_000)) return "nombreArbres|Nombre d'arbres invalide";
            }
        }
        return null;
    }

    @Override
    public List<String> enregistrer(String nomFichier, List<Ligne> lignes, String numeroImport) {
        int crees = 0;
        int misAJour = 0;
        for (Ligne ligne : lignes) {
            boolean cree = switch (ligne.genre()) {
                case VARIETE -> variete(ligne);
                case PRESSOIR -> pressoir(ligne);
                case RESSOURCE -> ressource(ligne);
                case VERGER -> verger(ligne);
            };
            if (cree) crees++; else misAJour++;
        }
        String genre = lignes.isEmpty() ? "élément" : switch (lignes.getFirst().genre()) {
            case VARIETE -> "variété";
            case PRESSOIR -> "pressoir";
            case RESSOURCE -> "ressource";
            case VERGER -> "verger";
        };
        return List.of(crees + " " + genre + "(s) créé(s)", misAJour + " " + genre + "(s) mis à jour");
    }

    private boolean variete(Ligne ligne) {
        Variete variete = mongoTemplate.findOne(Query.query(where("code").is(ligne.code())), Variete.class);
        boolean cree = variete == null;
        if (cree) {
            variete = new Variete();
            variete.setCode(ligne.code());
            variete.setDateCreation(horloge.instant());
            avancerCompteur(CompteurService.VARIETE, ligne.code());
        }
        variete.setNom(LecteurFichiers.texte(ligne.valeurs(), "nom"));
        variete.setRendementMoyenKgParHectare(LecteurFichiers.entier(LecteurFichiers.texte(ligne.valeurs(), "rendementMoyenKgParHectare")));
        variete.setMoisDebutRecolte(LecteurFichiers.entier(LecteurFichiers.texte(ligne.valeurs(), "moisDebutRecolte")));
        variete.setMoisFinRecolte(LecteurFichiers.entier(LecteurFichiers.texte(ligne.valeurs(), "moisFinRecolte")));
        mongoTemplate.save(variete);
        return cree;
    }

    private boolean pressoir(Ligne ligne) {
        Pressoir pressoir = mongoTemplate.findOne(Query.query(where("code").is(ligne.code())), Pressoir.class);
        boolean cree = pressoir == null;
        if (cree) {
            pressoir = new Pressoir();
            pressoir.setCode(ligne.code());
            pressoir.setDateCreation(horloge.instant());
            avancerCompteur(CompteurService.PRESSOIR, ligne.code());
        }
        JsonNode valeurs = ligne.valeurs();
        pressoir.setNom(LecteurFichiers.texte(valeurs, "nom"));
        pressoir.setDelegation(ImportMeteo.delegation(LecteurFichiers.texte(valeurs, "delegation")));
        pressoir.setLocalisation(new GeoJsonPoint(LecteurFichiers.decimal(LecteurFichiers.texte(valeurs, "longitude")),
                LecteurFichiers.decimal(LecteurFichiers.texte(valeurs, "latitude"))));
        pressoir.setCapaciteJournaliereKg(LecteurFichiers.entier(LecteurFichiers.texte(valeurs, "capaciteJournaliereKg")));
        String telephone = LecteurFichiers.texte(valeurs, "telephone");
        if (telephone != null) {
            pressoir.setTelephone(telephone);
        }
        mongoTemplate.save(pressoir);
        return cree;
    }

    private boolean ressource(Ligne ligne) {
        JsonNode valeurs = ligne.valeurs();
        TypeRessource type = typeRessource(LecteurFichiers.texte(valeurs, "type"));
        Ressource ressource = mongoTemplate.findOne(Query.query(where("code").is(ligne.code())), Ressource.class);
        boolean cree = ressource == null;
        if (cree) {
            ressource = new Ressource();
            ressource.setCode(ligne.code());
            ressource.setType(type);
            ressource.setEtat(EtatRessource.DISPONIBLE);
            avancerCompteur("RESSOURCE_" + type.name(), ligne.code());
        }
        ressource.setNom(LecteurFichiers.texte(valeurs, "nom"));
        String matricule = LecteurFichiers.texte(valeurs, "matricule");
        if (matricule != null && (type == TypeRessource.TRACTEUR || type == TypeRessource.BENNE)) {
            ressource.setMatricule(matricule);
        }
        if (type == TypeRessource.BENNE) {
            ressource.setCapaciteKg(LecteurFichiers.entier(LecteurFichiers.texte(valeurs, "capaciteKg")));
        }
        if (type == TypeRessource.MATERIEL) {
            ressource.setQuantite(LecteurFichiers.entier(LecteurFichiers.texte(valeurs, "quantite")));
        }
        String etat = LecteurFichiers.texte(valeurs, "etat");
        if (etat != null) {
            ressource.setEtat(etatRessource(etat));
        }
        mongoTemplate.save(ressource);
        return cree;
    }

    private boolean verger(Ligne ligne) {
        Verger verger = mongoTemplate.findOne(Query.query(where("code").is(ligne.code())), Verger.class);
        JsonNode valeurs = ligne.valeurs();
        String nom = LecteurFichiers.texte(valeurs, "nom");
        if (nom != null) {
            verger.setNom(nom);
        }
        Double superficie = LecteurFichiers.decimal(LecteurFichiers.texte(valeurs, "superficieHa"));
        if (superficie != null) {
            verger.setSuperficieHa(superficie);
        }
        Integer arbres = LecteurFichiers.entier(LecteurFichiers.texte(valeurs, "nombreArbres"));
        if (arbres != null) {
            verger.setNombreArbres(arbres);
        }
        mongoTemplate.save(verger);
        return false;
    }

    private String position(JsonNode objet) {
        Double latitude = LecteurFichiers.decimal(LecteurFichiers.texte(objet, "latitude"));
        Double longitude = LecteurFichiers.decimal(LecteurFichiers.texte(objet, "longitude"));
        if (latitude == null || latitude < 34.0 || latitude > 35.5) return "latitude|Latitude hors de la région de Sfax (34 à 35,5)";
        if (longitude == null || longitude < 9.5 || longitude > 11.5) return "longitude|Longitude hors de la région de Sfax (9,5 à 11,5)";
        return null;
    }

    private void avancerCompteur(String compteur, String code) {
        Matcher numero = NUMERO.matcher(code);
        if (numero.find()) {
            compteurService.garantirMinimum(compteur, Long.parseLong(numero.group(1)));
        }
    }

    private static TypeRessource typeRessource(String valeur) {
        try {
            return valeur == null ? null : TypeRessource.valueOf(valeur.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException erreur) {
            return null;
        }
    }

    private static EtatRessource etatRessource(String valeur) {
        try {
            return EtatRessource.valueOf(valeur.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException erreur) {
            return null;
        }
    }
}
