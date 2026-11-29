# OliveConnect — Plan d'implémentation : chef d'équipe, responsable logistique, imports automatiques

> Rédigé le 28/11/2026 après analyse du dépôt (commits du 25 au 27/11). Il couvre les trois parties qui restent :
> fonctionnalité 8 (chef d'équipe), fonctionnalité 9 (responsable logistique), fonctionnalité 10 (imports automatiques).
> Maquettes : `docs/wireframes/maquettes-chef-logistique-imports.html` (+ `.png`), dessinées avec le style réel de l'application.
> Ce plan suit les règles de `05-decisions.md` (aucune abréviation dans l'application, une fonctionnalité complète à la fois :
> API + écran + tests, tests nommés comme des phrases).

---

## 1. État de départ

| Partie | Backend | Frontend | Conséquence |
|---|---|---|---|
| Chef d'équipe | Aucune adresse. `StatutTournee` prévoit `EN_COURS` et `LIVREE`, jamais atteints | `/chef-equipe` → `EspaceProvisoire` | Le flux métier s'arrête à « planifiée ». Le pressoir ne reçoit des bennes que grâce à `PressoirDemonstration`, qui **simule** le démarrage et la livraison |
| Responsable logistique | `/api/ressources` et `/api/equipes` déjà ouverts à son rôle ; pas d'indisponibilités datées, pas de remplacement (R4), pas d'approvisionnements | `/logistique` → `EspaceProvisoire` | Les pannes ne sont qu'un état sans dates ; une tournée planifiée garde une ressource en panne |
| Imports | Seulement `Parametres.imports` (fréquences) ; aucun planificateur, aucun fichier dans `data/` | Aucune page | Exigence III.2 de l'énoncé non couverte ; alertes de maturité automatiques impossibles |

**Ordre retenu** : 8 → 9 → 10. Le chef d'équipe débloque le flux complet (démonstration de bout en bout sans simulation).
La logistique s'appuie sur les tournées démarrées (ressource absente au départ). Les imports sont indépendants et peuvent
commencer en parallèle par une autre personne (voir § 9).

---

## 2. Rester compatible avec le style existant (liste de contrôle)

À vérifier pour **chaque écran** avant de le considérer terminé.

**Cadre et navigation**
- [ ] Chef d'équipe : copie du cadre `features/pressoir/mise-en-page` (en-tête blanc `h-16`, logo, cloche, « ? », initiales,
      bouton « Se déconnecter », **barre d'onglets en bas sur téléphone** `grid-cols-4`, menu en haut à partir de `lg`).
- [ ] Logistique : copie du cadre `features/collecte/mise-en-page` (menu en haut, **menu qui défile** sous l'en-tête sur
      téléphone, étiquette du rôle `bg-olive-100` à côté du logo, pastille rouge sur « Approvisionnements »).
- [ ] Imports : nouvelle entrée du menu foncé `mise-en-page-administration` (entre « Référentiels » et « Paramètres »).
- [ ] Fond `bg-gray-50`, contenu `mx-auto max-w-6xl` (chef) ou `max-w-7xl` (logistique), `px-4 py-6 sm:px-6 lg:py-8`.

**Éléments visuels** (mêmes classes que `reception-pressoir.html` et `styles.css`)
- [ ] Titre de page `text-2xl font-bold text-olive-900 sm:text-3xl` + date `text-gray-600`.
- [ ] Cartes `rounded-2xl border border-gray-200 bg-white p-4|p-5` ; carte mise en avant `border-olive-500`.
- [ ] Chiffres clés : grille `grid-cols-2 lg:grid-cols-4`, libellé `text-sm text-gray-500`, valeur `text-2xl font-bold`.
- [ ] Tableaux : `thead bg-gray-50 text-xs uppercase tracking-wide text-gray-500`, `divide-y divide-gray-100`, ligne vide
      « Chargement… » / message d'absence dans le `@empty`.
- [ ] Boutons : `.bouton-principal`, `.bouton-secondaire` ; champs : `.etiquette`, `.champ-saisie`, `.champ-filtre`,
      `.message-champ`, classe `en-erreur`.
- [ ] Choix en pastilles (`rounded-full border px-4 py-2`, sélection `border-olive-700 bg-olive-700 text-white`, `aria-pressed`).
- [ ] États : `app-badge-statut` ou pastille `rounded-full px-2.5 py-1 text-xs font-semibold` (olive = normal,
      ambre = à surveiller, rouge = problème, gris = terminé/archivé).
- [ ] Messages : succès `role="status"` « ✓ … » ; erreur `role="alert"` `border-red-200 bg-red-50 text-red-800` ;
      avertissement `bg-amber-50 text-amber-800`.

**Composants communs à réutiliser** (ne pas recréer)
`Logo`, `ClocheNotifications`, `BandeauNotification`, `VisiteGuidee` + `EtatVisiteGuidee`, `PageAide`,
`shared/ui/panneau-lateral`, `shared/ui/pagination`, `shared/ui/badge-statut`, `shared/carte/*` (Leaflet),
`shared/graphiques/graphique-temporel`, `shared/pipes/*`, `core/erreurs/message-erreur` (traduction des erreurs du serveur),
pages communes `compte/notifications` et `compte/profil`.

**Règles du projet**
- [ ] Pages chargées à la demande (`loadComponent`) et protégées par `roleGuard('CHEF_EQUIPE' | 'RESPONSABLE_LOGISTIQUE')`.
- [ ] Composants autonomes, état avec les signals, un service HTTP par espace (`chef-equipe.service.ts`,
      `logistique.service.ts`), modèles dans `*.modeles.ts` avec les **mêmes noms** que les records Java.
- [ ] Aucune abréviation dans le code et les écrans ; commentaires courts en français ; tests nommés comme des phrases.
- [ ] Bouton « ? » qui ouvre l'aide de l'écran (`aideDeLEcran()`), visite guidée de 5 étapes (`data-visite`).
- [ ] Mobile : boutons d'au moins 44 px de haut, saisie numérique avec `inputmode`, rien qui dépasse à 375 px de large.

---

## 3. Points à trancher avant de coder (propositions)

| # | Question | Proposition | Concerne |
|---|---|---|---|
| C-1 | `LIVREE` = « en route » ou « arrivée » ? (ouvert dans 05) | **« En route vers le pressoir »** : posé par le chef au départ du dernier verger. La réception reste possible en cours ou livrée (déjà codé) | Chef, pressoir |
| C-2 | Le chef peut-il changer de pressoir à la livraison ? (RG06) | **Non.** Seul le responsable de collecte modifie le pressoir ; le chef signale un problème (CH5) | Chef |
| C-3 | Quantité récoltée saisie en cumul ou en ajouts ? | **Cumul** (valeur affichée = total du verger) avec boutons « + 100 » / « + 500 » qui modifient le champ ; bornes 0 à 3 × l'estimation | Chef |
| C-4 | Peut-on livrer si un verger n'est pas « récolté » ? | **Non** (CH6) : chaque étape doit être « récoltée », ou retirée avec un motif (« verger pas mûr ») qui remet sa demande « validée » | Chef |
| C-5 | Ouvriers présents au départ | Nombre présent par équipe enregistré dans la tournée (pour le tableau de bord), sans changer l'état des ouvriers | Chef, logistique |
| L-1 | Une indisponibilité change-t-elle l'`etat` de la ressource ? | **Non** : l'état reste la situation durable (en panne, en révision) ; l'indisponibilité est une période datée. « Disponible le jour J » = état disponible **et** aucune période qui couvre J | Logistique, planification |
| L-2 | Stock du matériel | Champ `quantite` existant = stock ; nouveau champ `seuilStock` sur le matériel ; une commande reçue ajoute sa quantité | Logistique |
| L-3 | Remplacement d'une ressource (R4) sur une tournée **en cours** | **Oui**, pour une ressource absente ou en panne (CH2, CH5) ; même règle « une ressource par jour » | Logistique |
| L-4 | Besoin de filets de la semaine | Nouveau paramètre « filets par équipe et par jour » (section règles métier), défaut 6 | Logistique, paramètres |
| I-1 | Fichier avec des lignes refusées | **Lignes valides gardées**, résultat « Partiel » ; fichier illisible ou entêtes faux → « Fichier refusé », rien n'est enregistré (RG08) | Imports |
| I-2 | Alerte de maturité automatique répétée (ouvert dans 05) | **Une seule alerte ouverte ou prise en charge par verger** ; une nouvelle seulement après résolution | Imports, collecte |
| I-3 | Alertes automatiques sans auteur, alertes météo par zone (ouvert dans 05) | Champ `origine` (AGRICULTEUR / CAPTEUR) ; **pas d'alerte météo par zone** dans cette version (la météo sert au tableau de bord et à la fiche verger) | Imports, alertes |
| I-4 | Capacité importée et capacité publiée par le responsable | **La capacité publiée par le responsable l'emporte** ; l'import ne remplit que les jours sans publication | Imports, pressoir |
| I-5 | Où lire les fichiers | Dossier `data/<source>/` configurable (`oliveconnect.imports.dossier`) ; fichier traité déplacé dans `data/<source>/archive/` (déjà exclu de git) | Imports |

Une fois tranchés, chaque point est ajouté à `05-decisions.md` (section « Points tranchés pendant le codage »).

---

## 4. Fonctionnalité 8 — Espace du chef d'équipe (UC30 à UC34)

Maquettes CH1 à CH8. Adresses `/api/chef-equipe/**` réservées à `CHEF_EQUIPE` (et à l'administrateur, règle R3).
Le chef n'agit que sur **ses** tournées (`chefEquipeId` = compte du jeton) et seulement **le jour prévu** (décision 4).

### 4.1 Modèle de données (package `tournee`)
| Changement | Détail |
|---|---|
| `Tournee.Etape` | ajouter `Integer quantiteRecolteeKg`, `int avancementPourcent`, `StatutRecolte statutVerger`, `boolean retiree`, `String motifRetrait` (méthodes `avecSaisie(...)`, `retirer(motif)`) |
| `Tournee` | ajouter `Instant dateDepart`, `Instant dateLivraison`, `List<ControleDepart> controlesDepart`, `List<Probleme> problemes` (sous-documents), `Map<String,Integer> ouvriersPresents` (équipe → présents) |
| `Tournee.ControleDepart` (record) | `ressourceId`, `code`, `present` (boolean), `commentaire` |
| `Tournee.Probleme` (record) | `TypeProbleme type`, `ressourceId`, `vergerId`, `description`, `Instant date`, `auteurId`, `boolean traite` |
| `TypeProbleme` (enum) | PANNE_RESSOURCE, RESSOURCE_ABSENTE, ACCES_IMPOSSIBLE, VERGER_PAS_MUR, METEO, AUTRE (avec libellés) |
| Index | `chef_date` existe déjà ({chefEquipeId, date}) : suffisant pour « mes tournées » |

### 4.2 Services et règles (nouveau `EspaceChefEquipeService`)
| Action | Règles | Effets |
|---|---|---|
| Lister mes tournées (aujourd'hui, à venir, terminées) | filtre `chefEquipeId` du jeton ; tri par date | — |
| Consulter une tournée / un verger | 403 si autre chef ; fiche verger : agriculteur + téléphone, position, variété, maturité, signalements non résolus | — |
| **Démarrer** | statut PLANIFIEE ; `date == aujourd'hui` (Africa/Tunis) sinon 409 « prévue le … » ; contrôles de départ enregistrés | tournée et demandes → EN_COURS ; vergers → EN_RECOLTE ; agriculteurs prévenus (notification + SMS selon préférences) ; ressource absente → problème RESSOURCE_ABSENTE + notification `RESPONSABLE_LOGISTIQUE` et `RESPONSABLE_COLLECTE` |
| **Mettre à jour une étape** | statut EN_COURS ; quantité 0 ≤ q ≤ 3 × estimée ; avancement 0–100 ; verrou optimiste (409 « modifiée par quelqu'un d'autre ») | `Verger.statutRecolte` mis à jour ; agriculteur prévenu (« 2 100 kg récoltés, 50 % ») — au plus une notification par étape toutes les 10 min pour éviter le bruit |
| Retirer une étape | motif obligatoire | demande → VALIDEE (à replanifier), historique ; responsables de collecte prévenus |
| **Signaler un problème** | tournée du jour du chef | rangé dans `problemes` ; notification logistique + collecte ; la logistique confirme la panne (§ 5) |
| **Livrer** | statut EN_COURS ; toutes les étapes non retirées « récoltées » (C-4) | tournée → LIVREE, `dateLivraison` ; pressoir prévenu (`notifierPersonne` des responsables rattachés au pressoir) ; collecte prévenue |

### 4.3 Adresses
| Méthode et adresse | Rôle |
|---|---|
| `GET /api/chef-equipe/tournees?periode=AUJOURDHUI\|A_VENIR\|TERMINEES` | liste |
| `GET /api/chef-equipe/tournees/{id}` | fiche avec étapes et ressources |
| `GET /api/chef-equipe/tournees/{id}/etapes/{ordre}/verger` | fiche verger (CH4) |
| `POST /api/chef-equipe/tournees/{id}/demarrer` | corps : contrôles de départ, ouvriers présents, commentaire |
| `PUT /api/chef-equipe/tournees/{id}/etapes/{ordre}` | quantité, avancement, état du verger |
| `POST /api/chef-equipe/tournees/{id}/etapes/{ordre}/retirer` | motif |
| `POST /api/chef-equipe/tournees/{id}/problemes` | type, ressource, verger, description |
| `POST /api/chef-equipe/tournees/{id}/livrer` | — |

### 4.4 Effets sur le code existant
- `pressoir/ReceptionService.repartir(...)` : utiliser `quantiteRecolteeKg` quand il est saisi, sinon l'estimée (décision 11 complète).
- `pressoir/ReceptionService` : la clôture ignore les étapes retirées.
- `collecte/tournees` (RC2) : afficher l'avancement, le récolté / estimé et les problèmes signalés (données déjà dans la fiche).
- `agriculteur/demandes` : afficher « en cours · 2 100 kg récoltés » sur une demande en cours.
- `demonstration/PressoirDemonstration` : garder la tournée « livrée » de démonstration ; ajouter `ChefEquipeDemonstration`
  (compte `karim.trabelsi@oliveconnect.tn`, une tournée planifiée **aujourd'hui** prête à démarrer, une à venir, une terminée).

### 4.5 Frontend (`features/chef-equipe/`)
| Fichier | Écran |
|---|---|
| `mise-en-page/mise-en-page-chef-equipe.{ts,html}` | cadre (copie du pressoir, onglets Aujourd'hui · Tournées · Signaler · Aide) |
| `aujourdhui/aujourdhui-chef-equipe` | CH1 + cas « aucune tournée » (CH8) |
| `depart/verification-depart` | CH2 (liste à cocher, ouvriers présents) |
| `tournee/tournee-en-cours` + `tournee/saisie-etape` | CH3 (saisie par étape, rechargement à chaque notification) |
| `verger/fiche-verger-tournee` | CH4 (carte `shared/carte`, lien itinéraire `geo:` / OpenStreetMap) |
| `probleme/signaler-probleme` | CH5 |
| `livraison/livraison-pressoir` | CH6 |
| `tournees/mes-tournees` | CH7 (onglets À venir / Terminées) |
| `aide/aide-chef-equipe`, `visite/visite-chef-equipe` | aide de chaque écran, visite de 5 étapes |
| `chef-equipe.service.ts`, `chef-equipe.modeles.ts` | appels et modèles |
Routes : remplacer `{ path: 'chef-equipe', component: EspaceProvisoire }` par un bloc `children` comme `/pressoir`
(+ `notifications`, `profil`).

### 4.6 Tests
- Backend `EspaceChefEquipeTest` : `demarrage_refuse_si_tournee_d_un_autre_chef`, `demarrage_refuse_si_ce_n_est_pas_le_jour_prevu`,
  `demarrage_passe_tournee_et_demandes_en_cours_et_previent_les_agriculteurs`, `ressource_absente_au_depart_previent_la_logistique`,
  `quantite_negative_ou_trop_grande_refusee`, `saisie_met_a_jour_l_etat_du_verger`, `modification_simultanee_refusee`,
  `livraison_refusee_si_un_verger_n_est_pas_recolte`, `livraison_previent_le_pressoir`, `etape_retiree_remet_la_demande_validee`,
  `repartition_de_la_benne_utilise_les_quantites_recoltees` (dans `EspacePressoirTest`).
- Frontend : service (adresses), saisie d'étape (bornes, boutons +100/+500), garde du rôle.

---

## 5. Fonctionnalité 9 — Espace du responsable logistique (UC40 à UC42)

Maquettes LG1 à LG8. Nouvelles adresses `/api/logistique/**` réservées à `RESPONSABLE_LOGISTIQUE` et à l'administrateur ;
`/api/ressources` et `/api/equipes` sont réutilisées telles quelles.

### 5.1 Modèle de données (package `ressource`)
| Changement | Détail |
|---|---|
| Nouvelle collection `indisponibilites` | `ressourceId`, `code` et `type` copiés, `LocalDate debut`, `LocalDate fin` (incluse), `MotifIndisponibilite motif` (PANNE, REVISION, CONGE, AUTRE), `detail`, `auteurId`, `dateCreation`, `boolean annulee` ; index `{ressourceId:1, debut:1, fin:1}` et `{debut:1, fin:1}` |
| `Ressource` (matériel) | ajouter `Integer seuilStock` (L-2) |
| Nouvelle collection `approvisionnements` | numéro `AP-0001` (collection `compteurs`), `ressourceId` du matériel, `designation`, `quantite`, `fournisseur`, `StatutApprovisionnement` (A_COMMANDER, COMMANDEE, RECUE, ANNULEE), `dateDemande`, `dateLivraisonPrevue`, `dateReception`, historique ; `@Version` |
| `Tournee` | historique : nouveau changement « ressource remplacée » (ancien code → nouveau code, motif) dans `historique` ou liste `remplacements` |

### 5.2 Services et règles
| Service | Règles |
|---|---|
| `IndisponibiliteService` | début ≤ fin ; pas dans le passé (sauf aujourd'hui) ; chevauchement avec une autre période de la même ressource → 409 ; **conflits** renvoyés : tournées planifiées ou en cours qui utilisent la ressource pendant la période |
| `PlanificationService` (existant) | ressources proposées et contrôle « ressource indisponible » : ajouter « aucune période ne couvre la date » (L-1) ; idem pour les ouvriers d'une équipe (« 7 sur 8 disponibles ») |
| `RemplacementService` | tournée PLANIFIEE ou EN_COURS (L-3) ; même type de ressource ; remplaçante disponible ce jour-là et libre (une ressource par jour) ; verrou optimiste ; chef + collecte prévenus ; historique |
| `CalendrierService` | pour une période (7 jours) et un type : cases ressource × jour = tournée (numéro, statut), indisponibilité (motif) ou conflit ; **agrégation MongoDB** sur `tournees` (`$match` date, `$unwind` affectations, `$group` par ressource et jour) + lecture des indisponibilités |
| `AccueilLogistiqueService` | chiffres du jour et de demain (libres / total par type), indisponibles, **à traiter** : conflits, ressources absentes au départ, pannes signalées par les chefs (`Tournee.problemes` non traités), matériel sous le seuil |
| `ApprovisionnementService` | transitions A_COMMANDER → COMMANDEE → RECUE (ajoute la quantité au stock) ou ANNULEE ; besoin de la semaine = équipes des tournées planifiées × paramètre « filets par équipe et par jour » (L-4) |

### 5.3 Adresses
| Méthode et adresse | Écran |
|---|---|
| `GET /api/logistique/accueil` | LG1 |
| `GET /api/logistique/calendrier?du=&au=&type=` | LG2, LG8 |
| `GET/POST /api/logistique/indisponibilites`, `POST /api/logistique/indisponibilites/{id}/annuler` | LG3 |
| `POST /api/logistique/indisponibilites/verification` | conflits affichés pendant la saisie (LG3) |
| `GET /api/logistique/tournees/{id}/remplacements/options?ressourceId=` | LG4 (ressources proposées) |
| `POST /api/logistique/tournees/{id}/remplacements` | LG4 |
| `POST /api/logistique/problemes/{tourneeId}/{index}/traiter` | LG1 (« Confirmer la panne » → crée la période d'indisponibilité) |
| `GET/POST/PUT /api/logistique/approvisionnements`, `POST …/{id}/commander`, `…/{id}/recevoir`, `…/{id}/annuler` | LG7 |
| `GET /api/ressources`, `GET /api/equipes` (existants) | LG5, LG6 |

### 5.4 Frontend (`features/logistique/`)
| Fichier | Écran |
|---|---|
| `mise-en-page/mise-en-page-logistique` | cadre (copie de la collecte) : Accueil · Calendrier · Ressources · Équipes · Approvisionnements · Aide |
| `accueil/accueil-logistique` | LG1 |
| `calendrier/calendrier-ressources` + `calendrier/grille-calendrier` | LG2 (grille CSS faite maison, décision 20) et LG8 (liste du jour sous `lg`) |
| `calendrier/panneau-indisponibilite` | LG3 (`shared/ui/panneau-lateral`) |
| `calendrier/panneau-remplacement` | LG4 |
| `ressources/ressources-logistique` | LG5 : **déplacer** `formulaire-ressource` et `fiche-equipe` de `features/administration/ressources/` vers `shared/ressources/` puis les utiliser dans les deux espaces (pas d'import d'un espace vers un autre) ; colonne « Indisponible » ajoutée |
| `equipes/equipes-logistique` | LG6 |
| `approvisionnements/approvisionnements-logistique` | LG7 |
| `aide/aide-logistique`, `visite/visite-logistique`, `logistique.service.ts`, `logistique.modeles.ts` | — |

### 5.5 Tests
- Backend `EspaceLogistiqueTest` : `indisponibilite_refusee_si_fin_avant_debut`, `indisponibilite_qui_chevauche_une_autre_refusee`,
  `indisponibilite_signale_la_tournee_qui_utilise_la_ressource`, `ressource_indisponible_n_est_pas_proposee_a_la_planification`,
  `planification_refusee_avec_une_ressource_indisponible_ce_jour`, `remplacement_refuse_si_la_remplacante_est_deja_prise`,
  `remplacement_previent_le_chef_et_la_collecte`, `calendrier_montre_tournees_indisponibilites_et_conflits`,
  `commande_recue_augmente_le_stock`, `materiel_sous_le_seuil_apparait_a_traiter`, `autre_role_refuse`.
- Frontend : grille du calendrier (cases, conflits), panneau d'indisponibilité (contrôles), service.

---

## 6. Fonctionnalité 10 — Imports automatiques (UC63, UC70, UC71)

Maquettes IM1 à IM4. Nouveau package `importation`. Adresses `/api/administration/imports/**` (administrateur).

### 6.1 Sources et fichiers (`data/`, exemples à créer)
| Source | Fichier | Contenu | Clé d'upsert (décision 6) |
|---|---|---|---|
| Référentiels | `referentiels/varietes.json`, `pressoirs.json`, `ressources.json`, `vergers.json` | données de référence | `code` (VAR-01, PR-01, TR-03, V-0012) |
| Météo | `meteo/meteo_AAAAMMJJ.csv` | `delegation;date;heure;temperature;pluieMm;humidite;ventKmh` | ajout (série temporelle) |
| Maturité | `maturite/maturite_AAAAMMJJ.csv` | `codeVerger;date;heure;indice;capteur` | ajout + `Verger.niveauMaturite` |
| Capacité pressoirs | `pressoirs/capacite.json` | `[{codePressoir, date, maximumKg}]` | (pressoir, date) dans `capacites_pressoirs` si non publiée (I-4) |
Chaque dossier contient un fichier valide **et** un fichier avec des erreurs volontaires (pour la démonstration et les tests).

### 6.2 Modèle de données
| Collection | Détail |
|---|---|
| `imports` | numéro `IMP-0001`, `SourceImport` (REFERENTIELS, METEO, MATURITE, CAPACITE_PRESSOIRS), `fichier`, `debut`, `dureeMillisecondes`, `ResultatImport` (REUSSI, PARTIEL, FICHIER_REFUSE, AUCUN_FICHIER), `lignesLues`, `lignesAcceptees`, `lignesRefusees`, `refus` (sous-documents : ligne, champ, valeur, raison — 200 au plus), `effets` (textes courts), `lancePar` (null = planificateur) ; index `{source:1, debut:-1}` ; **TTL 180 jours** |
| `releves_meteo` | **collection time-series** (`timeField: date`, `metaField: delegation`) — module BD massives |
| `releves_maturite` | **collection time-series** (`timeField: date`, `metaField: vergerId`) |
| `Alerte` (existant) | ajouter `OrigineAlerte origine` (AGRICULTEUR par défaut, CAPTEUR), `String importId` ; `agriculteurId` = propriétaire du verger |

### 6.3 Traitement
1. **Planificateur dynamique** `PlanificateurImports implements SchedulingConfigurer` : un déclencheur par source qui relit
   `Parametres.imports` (fréquences déjà existantes ; `CHAQUE_JOUR` = 2 h, Africa/Tunis) → une modification des paramètres
   s'applique sans redémarrer (décision 9).
2. `ImportService.importer(source, lancePar)` : trouve le plus ancien fichier non archivé de la source, sinon AUCUN_FICHIER.
3. **Lecture** : `LecteurCsv` (séparateur « ; », UTF-8, entêtes vérifiés) et `LecteurJson` (Jackson) → lignes brutes.
4. **Contrôle de conformité** par source (`ValidateurMaturite`, …) : format, bornes, référence existante (verger, pressoir),
   date pas dans le futur, doublon dans le fichier. Une ligne refusée n'est jamais enregistrée en partie.
5. **Enregistrement** en lot : `BulkOperations` (upsert par code pour les référentiels, insertion pour les relevés).
6. **Effets** : maturité du verger = dernier relevé ; **alerte automatique** si indice ≥ `seuilAlerteMaturite` et aucune alerte
   ouverte ou prise en charge pour ce verger (I-2) → notification aux responsables de collecte et à l'agriculteur.
7. **Archivage** : fichier déplacé dans `archive/` (nom + horodatage) ; journal `imports` enregistré ; échec → notification
   des administrateurs. Deux imports de la même source ne tournent jamais en même temps (verrou en mémoire).
8. **Test sans enregistrer** (IM3) : mêmes étapes 3–4 sur un fichier envoyé, renvoie le rapport sans rien écrire.

### 6.4 Adresses
| Méthode et adresse | Écran |
|---|---|
| `GET /api/administration/imports/sources` | IM1 (cartes : dernier, prochain, résultat) et IM3 (formats attendus) |
| `GET /api/administration/imports?source=&resultat=&du=&au=&page=` | IM1 (journal) |
| `GET /api/administration/imports/{id}`, `GET …/{id}/refus.csv` | IM2 |
| `POST /api/administration/imports/{source}/lancer`, `POST /api/administration/imports/lancer` | IM1 |
| `POST /api/administration/imports/{source}/verification` (fichier) | IM3 « Vérifier sans enregistrer » |
| `POST /api/administration/imports/{source}/fichier` (fichier) | IM3 « Importer ce fichier » (déposé dans le dossier puis importé) |

### 6.5 Frontend
- `features/administration/imports/imports-administration` (IM1 + panneau IM2) et `imports/sources-imports` (IM3) ;
  entrée « Imports » dans le menu de l'administration ; méthodes ajoutées à `administration.service.ts`.
- `features/collecte/alertes` : pastille « Automatique » et filtre « Origine » (IM4) ; fiche sans auteur.
- `features/administration/accueil` : carte « Derniers imports » (résultat de chaque source).
- Fichiers envoyés : mêmes protections que les photos (type reconnu au contenu, taille ≤ 5 Mo, nom fabriqué par le serveur).

### 6.6 Tests
- `ImportMaturiteTest` : `ligne_avec_verger_inconnu_refusee`, `indice_hors_bornes_refuse`, `date_future_refusee`,
  `lignes_valides_gardees_et_resultat_partiel`, `fichier_avec_mauvais_entetes_refuse_sans_rien_enregistrer`,
  `maturite_du_verger_mise_a_jour`, `alerte_automatique_creee_au_dessus_du_seuil`, `pas_de_seconde_alerte_tant_que_la_premiere_est_ouverte`,
  `fichier_archive_apres_import`.
- `ImportReferentielsTest` : `upsert_par_code_sans_doublon`, `ressource_archivee_non_restauree_par_l_import`.
- `ImportCapaciteTest` : `capacite_publiee_par_le_responsable_non_ecrasee`.
- `PlanificateurImportsTest` : `frequence_modifiee_appliquee_sans_redemarrer`, `deux_imports_de_la_meme_source_jamais_simultanes`.
- `AdministrationImportsTest` : droits (403 pour les autres rôles), journal paginé, verification sans écriture.

---

## 7. Impacts transverses

| Élément | Modification |
|---|---|
| `app.routes.ts` | blocs `chef-equipe` et `logistique` (+ `notifications`, `profil`, `aide`) ; route `administration/imports` ; suppression de `EspaceProvisoire` quand plus utilisé |
| `SecurityConfiguration` | rien à ouvrir : `@PreAuthorize` sur les nouveaux contrôleurs |
| `NotificationService` | réutilisé (`notifierPersonne`, `notifierRole`) ; nouvelles catégories inutiles (COLLECTE, ALERTE suffisent) |
| `Parametres` | règles métier : « filets par équipe et par jour » (L-4) ; aucun autre changement (les fréquences existent) |
| Supervision | carte « Imports » (dernier résultat par source) dans l'état des composants |
| Tableau de bord collecte | « tournées du jour » montre maintenant l'avancement réel |
| Démonstration (profil dev) | `ChefEquipeDemonstration`, `LogistiqueDemonstration` (indisponibilités, commande en cours, matériel sous le seuil), fichiers `data/` d'exemple |
| Documentation | `05-decisions.md` : fonctionnalités 8, 9, 10 et points tranchés ; mise à jour **finale** des diagrammes (séquences « démarrer / livrer », « import planifié ») comme prévu |

---

## 8. Découpage en étapes (chaque étape se termine par des tests verts)

| # | Étape | Contenu | Durée indicative |
|---|---|---|---|
| 8.1 | Modèle tournée | champs d'étape, contrôles de départ, problèmes ; migration sans perte des tournées existantes | 0,5 j |
| 8.2 | API chef | lister, consulter, démarrer, saisir, retirer, signaler, livrer + tests | 1,5 j |
| 8.3 | Écrans chef | cadre, CH1–CH8, aide, visite, démonstration | 2 j |
| 8.4 | Raccords | répartition des bennes, RC2, fiche demande agriculteur | 0,5 j |
| 9.1 | Indisponibilités | collection, service, planification (L-1) + tests | 1 j |
| 9.2 | Calendrier et accueil | agrégation, conflits, à traiter | 1 j |
| 9.3 | Remplacement (R4) | options, remplacement, notifications + tests | 0,5 j |
| 9.4 | Approvisionnements | collection, stock, seuils + tests | 1 j |
| 9.5 | Écrans logistique | cadre, LG1–LG8, composants déplacés dans `shared/ressources` | 2 j |
| 10.1 | Fichiers d'exemple | `data/` (valides + erreurs) | 0,5 j |
| 10.2 | Lecture, contrôle, enregistrement | 4 sources, collections time-series, archivage + tests | 2 j |
| 10.3 | Planificateur et alertes automatiques | `SchedulingConfigurer`, anti-doublon + tests | 1 j |
| 10.4 | Écrans imports | IM1–IM4, carte d'accueil, supervision | 1,5 j |
| — | Démonstration de bout en bout | inscription → récolte → planification → départ → saisie → livraison → pesée → tableau de bord ; import de maturité → alerte → demande urgente | 0,5 j |

**Total indicatif : environ 15 jours-personne.** Répartition proposée : une personne sur 8 puis 9 (même logique métier :
tournées et ressources), une autre sur 10 en parallèle (indépendant, module BD massives). Les deux se coordonnent sur
`Alerte.origine` et `PlanificationService`.

## 9. Définition de « terminé »

- [ ] Toutes les maquettes de la partie réalisées et vérifiées à 375 px et à 1280 px de large.
- [ ] Liste de contrôle du § 2 cochée.
- [ ] Scénario nominal et scénarios d'erreur testés côté serveur ; `./mvnw test` et `npm test` verts.
- [ ] Données de démonstration permettant de montrer la partie sans saisie préalable.
- [ ] Aide de chaque écran et visite guidée écrites.
- [ ] `05-decisions.md` complété (décisions et points tranchés).
