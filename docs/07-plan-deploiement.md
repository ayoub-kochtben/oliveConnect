# OliveConnect — Plan de déploiement pas à pas (partie V « Hébergement web »)

> Objectif : l'application est accessible depuis n'importe quel navigateur, chaque acteur se connecte avec son compte,
> les données sont sauvegardées et le serveur est supervisé (disponibilité, ressources, journaux, cache).
> Hébergement retenu : **un PC Windows, sans Docker, avec Nginx en proxy inverse**, joignable de deux façons :
> - sur le réseau local : `https://192.168.1.52` ou `https://oliveconnect.local` ;
> - depuis n'importe quel autre PC ou téléphone, même hors du réseau : **`https://<domaine>.ngrok-free.app`** (tunnel ngrok,
>   « déploiement en ligne » facultatif des exigences).

Ce plan suit trois documents :

| Document | Ce qu'il impose ou enseigne |
|---|---|
| **Exigences d'hébergement du projet** | serveur web Nginx (ou Apache) en proxy inverse ; déploiement local, en ligne facultatif ; **au moins 3 mesures de sécurité** et **au moins 3 mesures de performance** configurées dans le serveur web **et justifiées** ; fichiers de configuration visibles sur GitHub ; rapport sur Classroom (URL GitHub, choix d'architecture, justification des mesures, preuves et captures des tests) |
| **TP 5** — installation et configuration de Nginx | installation sous Windows, processus maître / workers, `stop` / `quit` / `reload` / `-t`, contextes de `nginx.conf` et héritage, `log_format` avec `$request_time`, gzip vérifié dans les DevTools, hôtes virtuels avec journaux dédiés, fichier `hosts`, page 404 personnalisée, `default_server` |
| **TP 6** — sécurité, performance et proxy inverse | `server_tokens off`, limitation de débit (`limit_req_zone` / `limit_req` avec `burst`), blocage des fichiers cachés et sensibles, zone protégée par `allow` / `deny`, `try_files` comme garde-fou, protection XSS, `proxy_pass`, `proxy_cache_path` / `proxy_cache` / `proxy_cache_valid`, journal avec `$upstream_cache_status` (MISS / HIT) |

La correspondance exigence par exigence est en fin de document (« Conformité aux exigences et aux TP »).

État du poste relevé le 08/12/2026 :

| Élément | État |
|---|---|
| Java 21 | installé (21.0.9) |
| Node.js | installé |
| MongoDB 7.0 | installé, service Windows `MongoDB` démarré |
| MongoDB Database Tools (`mongodump`) | ✅ 100.20.1 (zip) dans `C:\oliveconnect\outils\mongodb-database-tools\bin` |
| Nginx | ✅ 1.30.8, stable pour Windows, dans `C:\oliveconnect\outils\nginx` |
| WinSW / mkcert | ✅ WinSW 2.12.0 dans `C:\oliveconnect\outils\winsw`, mkcert 1.4.4 dans `C:\oliveconnect\outils` |
| Dossiers `C:\oliveconnect\…` | ✅ créés |
| Mise en veille sur secteur | ✅ désactivée (sur batterie : inchangée, 20 min) |
| ngrok | **absent** → compte et installation (étape 7) |
| Adresse IP sur le réseau | ⚠️ **à fixer par l'équipe** : 192.168.1.52 au premier relevé, **10.17.107.181** (DHCP, autre réseau) le 08/12 au soir. Toutes les mentions de `192.168.1.52` dans ce plan sont à remplacer par l'adresse fixée sur le réseau de la soutenance. |

Étape 1 faite le 08/12/2026 sur la branche `feature/deploiement` (partie de `origin/main`) : 200 tests backend et
57 tests frontend verts ; démarrage réel en profil `prod` vérifié (écoute sur `127.0.0.1` seulement, journal dans un
fichier, `/actuator/prometheus` en 200).

Chaque étape se termine par un **contrôle** : on ne passe à la suivante que s'il est vert. Chaque contrôle marqué 📷
produit une **preuve** (capture ou sortie de commande) rangée dans `docs/preuves/` pour le rapport.

---

## Vue d'ensemble

| # | Étape | Résultat | Durée estimée |
|---|---|---|---|
| 0 | Préparer le serveur | IP fixe, logiciels installés, dossiers créés | 1 h |
| 1 | Adapter le code pour la production | journaux en fichier, mesures Prometheus, en-têtes du proxy | 1 h 30 |
| 2 | Installer la base et l'API | MongoDB protégé, API en service Windows | 1 h 30 |
| 3 | **Installer et structurer Nginx** (TP 5) | cycle de vie maîtrisé, hôtes virtuels, journaux, `default_server`, pages d'erreur | 2 h |
| 4 | HTTPS sur le réseau local | `https://192.168.1.52`, redirection 80 → 443, GPS du téléphone fonctionnel | 1 h |
| 5 | **Sécurité du serveur web** (TP 6, partie 2) | 7 mesures configurées, justifiées et prouvées | 1 h 30 |
| 6 | **Performance du serveur web** (TP 5 gzip, TP 6 partie 3) | 6 mesures configurées, mesurées et prouvées | 1 h 30 |
| 7 | Ouvrir l'accès avec ngrok | `https://<domaine>.ngrok-free.app` depuis n'importe quel PC | 1 h |
| 8 | Pare-feu | seuls les ports 80 et 443 ouverts | 20 min |
| 9 | Sauvegardes | copie hors serveur, restauration testée | 1 h |
| 10 | Journaux | rotation de l'API et de Nginx | 45 min |
| 11 | Disponibilité (sondes blackbox_exporter) | pourcentage de disponibilité, tableau Grafana | 45 min |
| 12 | Ressources (Prometheus + Grafana) | tableaux de bord serveur et API | 2 h |
| 13 | Test de charge (k6) | preuve des 100 utilisateurs et des 10 s | 1 h |
| 14 | Documentation, rapport et livrables | configuration sur GitHub, rapport sur Classroom | 2 h 30 |
| 15 | Répétition de la soutenance | redémarrage complet réussi, parcours sur téléphone | 30 min |

Chemin d'une requête :

```
PC ou téléphone hors du réseau ──HTTPS──► ngrok (Internet) ──tunnel sortant──► agent ngrok ──► Nginx 127.0.0.1:8088 ─┐
PC ou téléphone sur le Wi-Fi ───HTTPS──► Nginx 192.168.1.52:443 (oliveconnect.local) ─────────────────────────────┤
                                                                                                                   ▼
                     emplacements communs : /api/public/ ──► cache Nginx ──┐
                                            /api/, /ws ─────────────────────┴─► API 127.0.0.1:8081 ──► MongoDB 127.0.0.1:27017
                                            /          ──► C:\oliveconnect\web (interface Angular)
```

Le tunnel ngrok est **sortant** : rien n'est ouvert sur la box Internet, et l'API comme MongoDB restent invisibles de
l'extérieur. Nginx est le **seul** point d'entrée : c'est sur lui que portent les mesures de sécurité et de performance.

Arborescence visée sur le serveur :

```
C:\oliveconnect\
 ├─ api\            oliveconnect.jar + service WinSW (oliveconnect-api.xml)
 ├─ web\            interface Angular construite (servie par Nginx)
 ├─ erreurs\        pages d'erreur personnalisées (403, 404, 429, 50x), hors de web\ pour survivre aux mises à jour
 ├─ cache\nginx\    cache du proxy inverse (proxy_cache_path)
 ├─ data\           fichiers des sources externes (imports) + archive\
 ├─ uploads\        photos des signalements
 ├─ sauvegardes\    sorties de mongodump
 ├─ logs\           api\, nginx\
 ├─ certificats\    certificat HTTPS du réseau local
 └─ outils\         nginx, winsw, ngrok, prometheus, windows_exporter, uptime-kuma, k6
```

Arborescence visée dans le dépôt (tout ce qui sert au déploiement, **sans aucun secret**) :

```
deploiement/
 ├─ README.md                     résumé, schéma, tableau des mesures + renvoi vers docs/08-deploiement.md
 ├─ nginx/                        ★ configuration réelle du serveur web, lue par le correcteur sur GitHub
 │   ├─ nginx.conf                contextes global / events / http, zones, hôtes virtuels
 │   ├─ oliveconnect-commun.conf  emplacements communs (/, /api, /ws, cache, fichiers interdits), inclus par chaque site
 │   ├─ proxy-api.conf            réglages du proxy inverse vers l'API
 │   ├─ securite-entetes.conf     en-têtes de sécurité, inclus dans chaque location qui pose ses propres en-têtes
 │   └─ erreurs/                  403.html, 404.html, 429.html, 50x.html
 ├─ ngrok/ngrok.exemple.yml       configuration du tunnel, jeton remplacé par <JETON_NGROK>
 ├─ services/                     fichiers WinSW : oliveconnect-api.xml (sans secrets), nginx.xml, prometheus.xml, uptime-kuma.xml
 ├─ scripts/
 │   ├─ construire.ps1            construit l'API et l'interface
 │   ├─ installer.ps1             crée les dossiers, copie les fichiers, installe les services
 │   ├─ recharger-nginx.ps1       nginx -t, puis nginx -s reload seulement si la configuration est valide
 │   ├─ verifier-securite.ps1     rejoue les tests de l'étape 5 et écrit leurs résultats dans docs/preuves/
 │   ├─ verifier-performance.ps1  rejoue les tests de l'étape 6
 │   ├─ mettre-a-jour.ps1         sauvegarde, arrêt, remplacement, redémarrage
 │   ├─ restaurer.ps1             mongorestore + photos
 │   ├─ copier-sauvegardes.ps1    copie hors serveur
 │   ├─ tourner-journaux-nginx.ps1
 │   └─ ngrok-ouvrir.ps1 / ngrok-fermer.ps1   démarre ou arrête l'accès extérieur
 ├─ mongodb/mongod.cfg            extrait : bindIp + authorization
 ├─ prometheus/prometheus.yml
 ├─ grafana/                      tableaux de bord exportés (JSON)
 ├─ k6/test-charge.js
 └─ variables.exemple.env         liste des variables, valeurs fictives
```

---

## Étape 0 — Préparer le serveur

1. **Fixer l'adresse IP** : réservation DHCP sur la box pour l'adresse MAC du PC (recommandé), ou IP statique dans
   Windows (Paramètres → Réseau → Wi-Fi → Modifier l'attribution IP). L'adresse ne doit plus changer d'ici la soutenance.
2. **Désactiver la mise en veille** du PC (Alimentation → Jamais) : un serveur endormi est « indisponible ».
3. **Installer** (téléchargements officiels uniquement) :
   - Nginx, **version stable pour Windows**, zip de nginx.org → `C:\oliveconnect\outils\nginx` (TP 5) ;
   - MongoDB Database Tools (msi) → fournit `mongodump` et `mongorestore` ;
   - WinSW (un seul exécutable, copié et renommé pour chaque service) → `C:\oliveconnect\outils\winsw` ;
   - mkcert → `C:\oliveconnect\outils\mkcert.exe`.
   ngrok, Prometheus, blackbox_exporter, windows_exporter, Grafana et k6 sont installés plus tard, à leur étape.
4. **Créer les dossiers** de l'arborescence ci-dessus.

```powershell
New-Item -ItemType Directory -Force C:\oliveconnect\api, C:\oliveconnect\web, C:\oliveconnect\erreurs, C:\oliveconnect\cache\nginx, C:\oliveconnect\data, C:\oliveconnect\uploads, C:\oliveconnect\sauvegardes, C:\oliveconnect\logs\api, C:\oliveconnect\logs\nginx, C:\oliveconnect\certificats, C:\oliveconnect\outils
```

**Contrôle** : `mongodump --version` répond ; `ipconfig` montre l'adresse fixée ; `C:\oliveconnect\outils\nginx`
contient `conf`, `html`, `logs`, `temp` et `nginx.exe`.

---

## Étape 1 — Adapter le code pour la production (branche `feature/deploiement`)

Ce sont les seules modifications du code ; tout le reste est de la configuration.

1. **Journal de l'API dans un fichier, avec rotation** (`application-prod.yml`) :
   ```yaml
   logging:
     file:
       name: ${DOSSIER_JOURNAUX:../logs/api}/oliveconnect.log
     logback:
       rollingpolicy:
         max-file-size: 10MB
         max-history: 30
         total-size-cap: 1GB
   ```
   La page Supervision continue de lire les dernières erreurs (`JournalRecent`).
2. **Mesures pour Prometheus** :
   - dépendance `io.micrometer:micrometer-registry-prometheus` dans `pom.xml` ;
   - `management.endpoints.web.exposure.include: health,info,prometheus` ;
   - `/actuator/prometheus` ouvert sans jeton dans `SecurityConfiguration` (Prometheus n'envoie pas de jeton) ;
   - `/actuator/**` n'est joignable par Nginx **que depuis le serveur lui-même** (`allow 127.0.0.1; deny all;`, étape 5),
     et l'API n'écoute que sur `127.0.0.1`.
3. **Derrière Nginx et ngrok** : `server.forward-headers-strategy: native` (adresse réelle du visiteur et protocole
   `https` d'origine lus dans `X-Forwarded-For` / `X-Forwarded-Proto`) et `server.address: ${ADRESSE_ECOUTE:127.0.0.1}`
   en production.
4. **Cache applicatif (facultatif)** : le cache exigé est fait par Nginx (étape 6). Si le temps le permet, ajouter
   Caffeine dans l'API pour les listes **authentifiées** que Nginx ne met pas en cache (`spring-boot-starter-cache`,
   `caffeine`, `@EnableCaching`, `@Cacheable` / `@CacheEvict` sur variétés et pressoirs, spec
   `maximumSize=500,expireAfterWrite=10m,recordStats` → `cache_gets_total` dans Prometheus).
5. **Tests** : `MesuresPrometheusTest` (« /actuator/prometheus répond sans jeton », « /actuator/env et /heapdump restent
   fermés »). Le profil de test lit `OUTIL_MONGODUMP` : sur le serveur,
   `$env:OUTIL_MONGODUMP = 'C:/oliveconnect/outils/mongodb-database-tools/bin/mongodump.exe'` avant `.\mvnw test`.
   `.\mvnw test` et `npm test` verts.

**Contrôle** : tous les tests passent ; commit sur `feature/deploiement`.

---

## Étape 2 — Installer la base et l'API

Trois scripts, à lancer dans cet ordre ; les deux marqués 🔑 demandent **PowerShell 7 ouvert en administrateur**.

1. **Protéger MongoDB** — 🔑 `deploiement\scripts\proteger-mongodb.ps1` :
   - comptes créés avec des mots de passe aléatoires de 32 caractères, **jamais affichés**, écrits dans
     `C:\oliveconnect\secrets\mongodb.env` (accès : administrateurs, SYSTEM, utilisateur courant) :

     | Compte | Rôles | Usage |
     |---|---|---|
     | `administrateur` | `root` | administration de MongoDB |
     | `oliveconnect` | `readWrite` sur **`oliveconnect_production`** | l'API en production, y compris ses sauvegardes `mongodump` |
     | `sauvegarde` | `backup`, `restore` | restaurations (étape 9), copies manuelles |
     | `developpement` | `readWrite` + `dbAdmin` sur `oliveconnect` et `oliveconnect_test` | développement et tests sur ce PC |

   - la production a **sa propre base** `oliveconnect_production` : les données et le compte de démonstration du
     développement (mot de passe connu, `application-dev.yml`) n'y sont pas ;
   - `MONGO_URI` et `MONGO_URI_TESTS` (compte `developpement`) enregistrées dans les variables de l'utilisateur :
     `mvnw spring-boot:run` et `mvnw test` continuent de fonctionner sur ce PC **après réouverture des terminaux et de
     l'éditeur** (`application-test.yml` lit `MONGO_URI_TESTS`) ;
   - `mongod.cfg` copié en `mongod.cfg.avant-securite`, puis `security.authorization: enabled` (`bindIp: 127.0.0.1`
     était déjà en place) et redémarrage du service ;
   - contrôle intégré : sans compte → lecture refusée ; compte `oliveconnect` → accepté ;
   - puis `ajuster-roles-mongodb.ps1` (appelé automatiquement, relançable seul) : les séries temporelles
     (`releves_meteo`, `releves_maturite`) sont stockées dans des collections cachées `system.buckets.*` que
     `readWrite` ne permet pas de lire. Sans ce rôle, **`mongodump` échoue et aucune sauvegarde n'est faite**. Rôles
     `lectureSeriesProduction` / `lectureSeriesDeveloppement` : `find` et `listIndexes` sur ces seules collections.
2. **Construire** — `deploiement\scripts\construire.ps1` (sans droits administrateur ; `-SansTests` pour aller vite) :
   API → `C:\oliveconnect\api\oliveconnect.jar`, interface → `C:\oliveconnect\web` (`robocopy /MIR`). Si le service
   tourne, il est arrêté pendant la copie puis relancé : c'est aussi le script de **mise à jour**.
3. **Installer l'API comme service** — 🔑 `deploiement\scripts\installer-api.ps1 [-AdresseIp <ip fixe>] [-DomaineNgrok <domaine>]` :
   - crée une fois le secret des jetons et demande le premier administrateur (adresse, téléphone, mot de passe saisis
     par vous, masqués) → `C:\oliveconnect\secrets\api.env` ;
   - remplit le modèle `deploiement\services\oliveconnect-api.xml` (sans secret dans git) →
     `C:\oliveconnect\api\oliveconnect-api.xml`, lisible seulement par les administrateurs et SYSTEM ;
   - Java réel (`java.home`, pas le raccourci `javapath`), démarrage automatique, dépendance à `MongoDB`, redémarrage
     après 10 s / 30 s / 60 s en cas d'arrêt anormal, sortie du service dans `logs\api\service` ;
   - installe, démarre et attend `UP`. Relancer avec `-Reinstaller` pour changer l'adresse IP ou ajouter ngrok.

   Variables placées dans le service (liste fictive dans `deploiement/variables.exemple.env`) :

   | Variable | Valeur |
   |---|---|
   | `SPRING_PROFILES_ACTIVE` | `prod` |
   | `MONGO_URI` | `mongodb://oliveconnect:<mot-de-passe>@127.0.0.1:27017/oliveconnect_production?authSource=admin` |
   | `SECRET_JETON` | 48 caractères aléatoires |
   | `ADMINISTRATEUR_EMAIL`, `ADMINISTRATEUR_TELEPHONE`, `ADMINISTRATEUR_MOT_DE_PASSE` | premier administrateur |
   | `PORT_API` / `ADRESSE_ECOUTE` | `8081` / `127.0.0.1` |
   | `ORIGINES_AUTORISEES` | `https://192.168.1.52,https://oliveconnect.local,https://localhost,https://<domaine>.ngrok-free.app` |
   | `DOSSIER_IMPORTS`, `DOSSIER_PHOTOS`, `DOSSIER_SAUVEGARDES`, `DOSSIER_JOURNAUX` | dossiers de `C:\oliveconnect` |
   | `OUTIL_MONGODUMP` | chemin de `mongodump.exe` |
   | `ADRESSE_GRAFANA` | rempli à l'étape 12 |

**Contrôle** : `Invoke-RestMethod http://127.0.0.1:8081/actuator/health` → `UP` ; le service est en démarrage
automatique ; `Stop-Process` sur le Java du service → il repart seul ; `mvnw test` passe toujours (nouveau terminal).

⚠️ Sur ce PC, le service Oracle `TNSLSNR.EXE` écoute aussi le port 8081, mais sur `::` (IPv6). L'API a
`127.0.0.1:8081` : toujours écrire **`127.0.0.1:8081`** (Nginx, Prometheus, sondes), jamais `localhost:8081`,
qui peut aboutir à Oracle par `::1`.

Fait le 08/12/2026 : service `oliveconnect-api` en marche (LocalSystem, automatique, dépend de MongoDB, redémarrage
10 s / 30 s / 60 s), santé `UP`, écoute sur `127.0.0.1` seulement, premier administrateur créé dans
`oliveconnect_production`, MongoDB refuse tout accès sans compte, `mongodump` réussit avec le compte de production,
200 tests backend verts avec le compte `developpement`. Reste à faire : l'essai d'arrêt brutal du Java du service
(il faut les droits administrateur).

---

## Étape 3 — Installer et structurer Nginx (TP 5)

### 3.1 Cycle de vie (TP 5, partie 1) 📷

Avant d'écrire la configuration du projet, faire une fois les manipulations du TP sur l'installation fraîche, depuis
`C:\oliveconnect\outils\nginx` :

```powershell
start nginx                                   # démarrage
curl.exe -I http://localhost/                 # page par défaut, en-tête Server
Get-Process nginx | Select-Object Id, WorkingSet64, StartTime   # 1 maître + 1 worker ; comparer la mémoire
Get-Content logs\nginx.pid                    # PID du processus maître
.\nginx.exe -t                                # validation de la syntaxe
.\nginx.exe -s reload                         # rechargement à chaud : nouveaux workers, sockets conservés
.\nginx.exe -s quit                           # arrêt gracieux : les requêtes en cours se terminent
.\nginx.exe -s stop                           # arrêt immédiat : connexions coupées
```

Introduire volontairement une faute (point-virgule manquant) dans `nginx.conf`, lancer `nginx -t` puis
`nginx -s reload` : le validateur signale la ligne, et l'instance en cours **continue avec l'ancienne configuration**.
Captures pour le rapport (réutilisables pour le compte rendu du TP 5). Fait le 08/12/2026 : sortie complète dans
[`docs/preuves/tp5-cycle-de-vie.txt`](preuves/tp5-cycle-de-vie.txt) (maître conservé et worker remplacé au
`reload` ; configuration fautive refusée, site toujours en 200 ; configuration d'origine gardée en
`conf\nginx.conf.origine` pour l'analyse des contextes).

À retenir pour Windows : Nginx pour Windows n'utilise réellement **qu'un seul worker** et au plus **1024 connexions**
par worker (méthode `select`) ; la configuration en tient compte (`worker_processes 1;`).

### 3.2 Configuration du projet : fichiers et contextes (TP 5, parties 2 et 3)

La configuration est découpée en quatre fichiers, **versionnés dans `deploiement/nginx/`** (la référence : ce plan ne
les recopie plus) et copiés dans `C:\oliveconnect\outils\nginx\conf\` par `installer-nginx.ps1` ou
`recharger-nginx.ps1`. Chaque directive est placée au contexte le plus haut où elle a un sens, et commentée avec le
numéro de la mesure (S1 à S7, P1 à P6) qu'elle met en œuvre.

| Fichier | Contenu |
|---|---|
| [`nginx.conf`](../deploiement/nginx/nginx.conf) | contextes global (`worker_processes 1`, journal des erreurs), `events` (`worker_connections 1024`), `http` (format de journal `oliveconnect`, `server_tokens off`, délais, zones de limitation, gzip, `open_file_cache`, `proxy_cache_path`, `upstream` avec `keepalive`) et les 4 hôtes virtuels : 0 par défaut (`return 444`), 1 HTTP → HTTPS, 2 HTTPS réseau local (+ `/actuator/` réservé à `127.0.0.1`), 3 ngrok sur `127.0.0.1:8088` (`real_ip`) |
| [`oliveconnect-commun.conf`](../deploiement/nginx/oliveconnect-commun.conf) | inclus par les hôtes 2 et 3 : racine Angular et `try_files`, pages d'erreur, fichiers interdits, durées de cache navigateur, `/api/` (avec la limitation renforcée des points d'entrée de connexion en location imbriquée), cache du proxy sur `/api/public/` et `/api/inscription/delegations`, WebSocket `/ws` |
| [`proxy-api.conf`](../deploiement/nginx/proxy-api.conf) | `proxy_pass` vers l'`upstream`, en-têtes `Host`, `X-Forwarded-For`, `X-Forwarded-Proto`, délais |
| [`securite-entetes.conf`](../deploiement/nginx/securite-entetes.conf) | `X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy`, `Permissions-Policy`, `Strict-Transport-Security`, `Content-Security-Policy` |

Points appris pendant les essais du 08/12/2026 (déjà corrigés dans les fichiers) :

- **`proxy_pass` seul envoie `Host: api_oliveconnect`** (nom de l'`upstream`), que Tomcat refuse (400) à cause du
  tiret bas : toute location vers l'API inclut `proxy-api.conf`, qui transmet l'en-tête `Host` du visiteur.
- **Clé du cache = chemin seul** (`proxy_cache_key $uri`) : la carte publique n'a pas de paramètres ; avec la clé par
  défaut, `?x=<aléatoire>` contournait le cache et chaque requête allait jusqu'à l'API et MongoDB.
- **`STALE`** après expiration : avec `proxy_cache_background_update`, Nginx sert l'ancienne copie tout de suite et la
  rafraîchit en arrière-plan ; un `MISS` ne se voit qu'à la toute première requête d'une adresse.
- **Hôte ngrok** : `server_name *.ngrok-free.app *.ngrok-free.dev *.ngrok.app` ; aucun nom à reporter dans
  `nginx.conf` à l'étape 7, puisque ce port ne reçoit que le tunnel.
- **CSP et Angular** : `ng build` insérait un petit script en ligne (styles critiques, « beasties ») que
  `script-src 'self'` bloque, ce qui aurait laissé le site **sans styles**. Corrigé par
  `optimization.styles.inlineCritical: false` dans `angular.json` (configuration `production`).
- **`curl` de Windows** (schannel) refuse le certificat mkcert faute de pouvoir vérifier sa révocation : ajouter
  `--ssl-no-revoke` (et `--cacert <racine mkcert>\rootCA.pem` tant que la racine n'est pas installée). Il ne gère pas
  HTTP/2 : HTTP/2 se vérifie dans les DevTools (colonne « Protocol » = `h2`).

Pourquoi un fichier inclus plutôt qu'un `add_header` dans `http` : **héritage** (TP 5, question 3). Une location qui
déclare un seul `add_header` (par exemple `Cache-Control`) **n'hérite plus d'aucun** `add_header` des contextes parents ;
sans l'`include` dans chaque location concernée, les en-têtes de sécurité disparaîtraient justement sur les fichiers
mis en cache. À l'inverse, `root`, `access_log` ou `limit_req` s'héritent tant qu'un sous-bloc ne les redéfinit pas
(exemple : `root C:/oliveconnect;` redéfini dans `/erreurs/`).

### 3.3 Hôtes virtuels, `hosts` et `default_server` (TP 5, partie 3) 📷

- **Nom local** : sur le serveur, ajouter `127.0.0.1 oliveconnect.local` dans
  `C:\Windows\System32\drivers\etc\hosts` ; sur les PC de l'équipe, `192.168.1.52 oliveconnect.local`. Nginx choisit
  l'hôte virtuel d'après l'en-tête **`Host`** de la requête ; le fichier `hosts` sert seulement à résoudre le nom en
  adresse IP. Les téléphones, qui n'ont pas de fichier `hosts` modifiable, utilisent l'adresse IP.
- **Journaux dédiés** : chaque hôte virtuel écrit dans son propre fichier (`local-`, `ngrok-`, `defaut-access.log`).
- **Hôte par défaut explicite** : sans lui, Nginx servirait l'application au **premier** bloc `server` déclaré pour
  toute adresse ou nom inconnu (par exemple un nom de domaine pointé vers la box par un tiers). Ici, il ferme la
  connexion (`return 444`). Sur le port 443, il porte **le même certificat** que le site : un navigateur qui ouvre
  `https://192.168.1.52` n'envoie pas de nom (SNI) pour une adresse IP, la poignée de main TLS se fait donc avec ce
  certificat, puis Nginx route la requête d'après l'en-tête `Host: 192.168.1.52` vers l'hôte virtuel 2. C'est la raison
  pour laquelle `ssl_reject_handshake` n'est **pas** utilisé : il casserait l'accès par adresse IP.

### 3.4 Pages d'erreur et service Windows

1. Écrire les pages `403.html`, `404.html`, `429.html`, `50x.html` (HTML5, aux couleurs d'OliveConnect, sans aucune
   information technique) dans `deploiement/nginx/erreurs/`, copiées dans `C:\oliveconnect\erreurs\` (la location
   `/erreurs/` a pour `root` `C:/oliveconnect` : `/erreurs/404.html` → `C:\oliveconnect\erreurs\404.html`).
2. `recharger-nginx.ps1` : copie `deploiement\nginx\*.conf`, `nginx -t`, puis `nginx -s reload` **seulement si** le
   test passe (sinon l'ancienne configuration est remise).
3. 🔑 `installer-nginx.ps1 [-AdresseIp <ip fixe>]` (PowerShell 7 administrateur) : copie la configuration et les pages
   (ancienne configuration gardée dans `conf\sauvegarde-…`), `nginx -t`, ajoute `127.0.0.1 oliveconnect.local` au
   fichier `hosts`, arrête un Nginx lancé à la main, installe le service WinSW `nginx` (`deploiement/services/nginx.xml` :
   démarrage automatique, arrêt **gracieux** par `nginx -s quit`, redémarrage en cas d'arrêt anormal, **pas** de
   dépendance à l'API pour pouvoir servir la page 50x et la carte en cache quand l'API est arrêtée).

Essais du 08/12/2026, Nginx lancé à la main avec la configuration du projet (le certificat de l'étape 4 a été créé
sans installer la racine mkcert) :

| Contrôle | Résultat |
|---|---|
| `nginx -t` | configuration valide |
| `http://localhost/carte` | `301` → `https://localhost/carte` |
| `https://localhost/` (racine mkcert fournie à curl) | `200`, en-têtes S3 / S7 présents, `Cache-Control: no-cache` |
| HTTP/2 (client .NET) | `HTTP/2.0` négocié |
| `Host: inconnu.test` en HTTP et en HTTPS | connexion fermée (`000`) |
| `/carte` (route Angular) / `/inexistant.js` | `200` / `404` avec la page « Page introuvable » |
| `/.env`, `/test.log`, `/x.yml`, `/.git/config` | `403` ×4 |
| `/actuator/health` depuis `127.0.0.1` / depuis l'adresse réseau | `200` / `403` |
| 10 connexions en rafale | `400` ×6 puis `429` ×4, page « Trop de requêtes », ligne `limiting requests` dans `local-error.log` |
| gzip sur `main-*.js` | 405 822 → 119 287 octets (71 % en moins), `Vary: Accept-Encoding` |
| cache du proxy sur `/api/public/vergers` | `MISS` (`amont=0.009`) puis `HIT` (`duree=0.000`) ; `?x=<aléatoire>` → `HIT` |
| hôte ngrok `127.0.0.1:8088` avec `X-Forwarded-For: 203.0.113.5` | `200`, journal au nom de `203.0.113.5`, `/actuator/` → `403`, port injoignable depuis le réseau |
| WebSocket `/ws` | `101 Switching Protocols` |

`installer-nginx.ps1` lancé le 08/12/2026 : service `nginx` en marche (LocalSystem, automatique), `oliveconnect.local`
résolu par le fichier `hosts`, `https://oliveconnect.local` → `200`, `http://` → `301`. Reste : vérifier l'absence de
violation CSP dans un navigateur une fois la racine mkcert installée (étape 4).

**Contrôle** 📷 :
- `nginx -t` → « syntax is ok » ;
- `Get-Content C:\oliveconnect\logs\nginx\local-access.log -Tail 5` montre l'adresse, la date, la méthode, l'URI, le
  statut, la taille et la durée ;
- `curl.exe -s -o NUL -w "%{http_code}" -H "Host: inconnu.test" http://192.168.1.52/` → `000` (connexion fermée) ;
- `https://oliveconnect.local/inexistant.js` → la page 404 personnalisée, avec le code **404** dans les DevTools ;
- depuis un téléphone sur le même Wi-Fi, `http://192.168.1.52` redirige vers HTTPS (après l'étape 4) et la connexion
  fonctionne.

---

## Étape 4 — HTTPS sur le réseau local

1. Créer le certificat avec tous les noms du site (le certificat est **déjà créé** le 08/12/2026, valable jusqu'au
   8 mars 2029, dossier `C:\oliveconnect\certificats` réservé aux administrateurs, SYSTEM et à l'utilisateur ; reste
   `mkcert -install`, qui fait confiance à la racine sur ce PC — Windows demande une confirmation) :
   ```powershell
   mkcert -install
   mkcert -cert-file C:\oliveconnect\certificats\oliveconnect.pem -key-file C:\oliveconnect\certificats\oliveconnect-key.pem oliveconnect.local 192.168.1.52 localhost 127.0.0.1
   ```
2. Nginx : déjà prévu à l'étape 3 (hôte virtuel 2, TLS 1.2 et 1.3 seulement, redirection 301 par l'hôte virtuel 1,
   `Strict-Transport-Security`). Le domaine ngrok n'est pas concerné par la redirection : ngrok fait lui-même le HTTPS
   (étape 7).
3. Sur chaque téléphone qui utilisera l'adresse locale : installer le certificat racine de mkcert (`mkcert -CAROOT`
   donne le dossier de `rootCA.pem`), sinon le navigateur affiche un avertissement. Avec l'adresse ngrok, rien à
   installer : le certificat de ngrok est reconnu partout.

Fait le 08/12/2026 sur le serveur : `mkcert -install` (racine dans le magasin « Autorités de certification racines de
confiance » de l'utilisateur, confirmé dans la fenêtre de Windows) ; `https://192.168.1.52` et
`https://oliveconnect.local` reconnus sans option par curl et par le navigateur ; `http://` → `301`. Dans le
navigateur : page d'accueil et carte publique stylées, 12 tuiles de carte chargées, protocole `h2`, **aucune erreur ni
violation CSP** dans la console.

Pour les téléphones, la partie **publique** de la racine est copiée dans
`C:\oliveconnect\certificat-racine-oliveconnect.crt` (la clé `rootCA-key.pem` du dossier `mkcert -CAROOT` ne quitte
jamais le serveur : qui la possède peut fabriquer des certificats acceptés par ces téléphones). L'envoyer par câble USB,
puis :
- Android : Paramètres → Sécurité → Chiffrement et identifiants → Installer un certificat → Certificat CA ;
- iPhone : ouvrir le fichier, installer le profil (Réglages → Général → VPN et gestion de l'appareil), puis activer la
  confiance totale (Réglages → Général → Informations → Réglages des certificats).
Depuis un téléphone, le port 443 n'est joignable qu'après les règles de pare-feu de l'étape 8.

**Contrôle** 📷 : `curl.exe -sI http://192.168.1.52/` → `301` vers `https://` ; `https://192.168.1.52` sans
avertissement sur un téléphone préparé ; le bouton « Ma position » remplit la position d'un verger (la géolocalisation
du navigateur exige HTTPS).

---

## Étape 5 — Sécurité du serveur web (TP 6, partie 2)

L'exigence demande **au moins 3** mesures configurées dans le serveur web et justifiées. Sept sont configurées ; les
quatre premières sont celles mises en avant dans le rapport.

| # | Mesure | Directives (fichier) | Menace contrée — justification | Preuve 📷 |
|---|---|---|---|---|
| S1 | **Chiffrement TLS et redirection HTTPS** | `listen 443 ssl`, `ssl_protocols TLSv1.2 TLSv1.3`, `return 301 https://…`, `Strict-Transport-Security` (`nginx.conf`, `securite-entetes.conf`) | mots de passe, jetons JWT et positions GPS circulent en clair sur le Wi-Fi sans TLS ; la redirection empêche de rester en HTTP par erreur ; HTTPS est aussi **requis** par le navigateur pour la géolocalisation | `curl.exe -sI http://192.168.1.52/` → `301` ; cadenas du navigateur ; détail du certificat |
| S2 | **Limitation de débit** | `limit_req_zone` par adresse IP : `connexion` 10 r/min (burst 5), `api` 10 r/s (burst 30) ; `limit_req_status 429` | essais de mots de passe en masse sur `/api/connexion`, envoi massif de SMS ou de courriels par « mot de passe oublié », saturation de l'API (déni de service) ; `rate` fixe le débit moyen, `burst` tolère une rafale courte (chargement d'une page = plusieurs appels) ; 429 plutôt que 503 pour ne pas faire croire à une panne | boucle de 10 tentatives de connexion → 6 réponses de l'API (`400` ou `401`) puis `429` ; ligne `limiting requests` dans `local-error.log` |
| S3 | **Masquage de la signature logicielle** | `server_tokens off;` (`http`) | un attaquant qui lit la version exacte de Nginx cherche directement les failles publiées pour cette version ; défense en profondeur : ne rien révéler gratuitement | `curl.exe -skI https://192.168.1.52/` → `Server: nginx` sans version ; page d'erreur sans version |
| S4 | **Fichiers cachés et sensibles interdits** | `location ~ /\.` et `location ~* \.(log\|ya?ml\|env\|…\|map\|pem\|key)$` → `deny all` (`oliveconnect-commun.conf`) | un fichier de configuration, de journal, une clé ou une carte de sources copié par erreur dans `web\` serait téléchargeable ; la règle protège même ce qu'on oublierait | `https://192.168.1.52/.env`, `/test.log`, `/x.yml` → `403` |
| S5 | **Zone d'administration technique restreinte** | `location /actuator/ { allow 127.0.0.1; deny all; }`, et `deny all` sur ngrok | `/actuator` expose l'état interne et les mesures de l'API : réservé au serveur | depuis un autre PC : `403` ; sur le serveur, `https://localhost/actuator/health` → `200` |
| S6 | **Hôte par défaut qui rejette** | `default_server` + `return 444` | requêtes par une adresse ou un nom non prévus (robots qui balaient les adresses IP) : rien n'est servi | `Host: inconnu.test` → connexion fermée |
| S7 | **En-têtes de sécurité et protection XSS** | `Content-Security-Policy`, `X-Content-Type-Options`, `X-Frame-Options`, `Referrer-Policy`, `Permissions-Policy` ; délais `client_*_timeout` ; `client_max_body_size 6m` | la CSP n'autorise que les scripts du site (un script injecté ne s'exécute pas), en plus de l'échappement automatique d'Angular ; pas d'affichage dans un cadre (clickjacking) ; corps de requête et clients lents bornés | `curl.exe -skI` montre les en-têtes ; envoi d'un fichier de 7 Mo → `413` |

Équivalents du TP 6, partie 1 (PHP/FastCGI) : l'application n'utilise pas PHP mais une API Java derrière
`proxy_pass`, donc `cgi.fix_pathinfo` ne s'applique pas. Le même principe est appliqué : `try_files $uri =404;` sur
les fichiers statiques garantit que seul un fichier **existant** est servi, et rien n'est transmis à l'API en dehors
des préfixes `/api/` et `/ws`. La protection XSS repose sur Angular (échappement de toute valeur affichée) et sur la
CSP (S7).

Fait le 08/12/2026 :
1. Configuration en place (étape 3) ; dans le navigateur, **aucune violation CSP** (étape 4) — le script en ligne
   d'Angular a été supprimé par `"inlineCritical": false` dans `angular.json`.
2. 🧪 `deploiement\scripts\verifier-securite.ps1` (sans droits administrateur) rejoue **37 vérifications** et les
   enregistre dans [`docs/preuves/securite.txt`](preuves/securite.txt) : toutes OK. Détail par mesure :

   | Mesure | Vérifications |
   |---|---|
   | S1 | `http://` → `301` (nom et adresse IP) ; certificat vérifié sans `-k` ; **TLS 1.0 et 1.1 refusés, 1.2 et 1.3 acceptés** (`openssl s_client`) ; HSTS |
   | S2 | 10 connexions en rafale → 6 passent, 4 en `429` ; page « Trop de requêtes » ; trace `limiting requests` |
   | S3 | `Server: nginx` sur une page et sur une 404 ; version absente des pages d'erreur |
   | S4 | `/.env`, `/.git/config`, `/.htaccess`, `/oliveconnect.log`, `/application.yml`, `/sauvegarde.bak`, `/main.js.map`, `/rootCA-key.pem` → `403` |
   | S5 | `/actuator/health` : `200` depuis `127.0.0.1`, `403` depuis l'adresse réseau et par l'entrée ngrok ; `/actuator/prometheus` → `403` |
   | S6 | `Host: inconnu.test` en HTTP et HTTPS → connexion fermée ; `https://<adresse IP>` (sans SNI) → `200` |
   | S7 | 4 en-têtes + CSP, présents aussi sur les fichiers mis en cache ; 7 Mo → `413` ; `/api/profil` sans jeton → `401` |

   Le test des versions de TLS passe par **OpenSSL** (fourni avec Git pour Windows) : le `curl` de Windows 10 ne parle
   pas TLS 1.3 et son échec en TLS 1.1 ne prouverait rien sur le serveur.
   L'essai S2 bloque la connexion depuis `127.0.0.1` pendant environ une minute.

Reste pour le rapport : les mêmes essais S5 et S6 **depuis un autre PC du réseau** (après le pare-feu de l'étape 8), et
les captures 📷 (cadenas du navigateur, en-têtes dans les DevTools, page 429).

**Contrôle** 📷 : chaque ligne du tableau a sa preuve ; l'application fonctionne normalement (connexion, carte, photo,
notifications).

---

## Étape 6 — Performance du serveur web (TP 5 partie 2.4, TP 6 partie 3)

L'exigence demande **au moins 3** mesures. Six sont configurées ; les trois premières sont celles mises en avant.

| # | Mesure | Directives | Gain — justification | Preuve 📷 |
|---|---|---|---|---|
| P1 | **Mise en cache par le proxy inverse** | `proxy_cache_path` (`http`), `proxy_cache`, `proxy_cache_valid 200 60s`, `proxy_cache_lock`, `proxy_cache_use_stale` sur `/api/public/` ; 10 min sur la liste des délégations | la carte publique est la page la plus consultée et la même pour tous : une seule requête vers l'API et MongoDB par minute au lieu d'une par visiteur ; si l'API tombe, la dernière copie reste servie (disponibilité) ; les réponses liées à un compte ne sont jamais mises en cache | 1re requête `X-Cache-Statut: MISS`, suivantes `HIT` ; `duree=` dans le journal : HIT ≈ 0,001 s contre plusieurs dizaines de ms en MISS |
| P2 | **Compression gzip** | `gzip on`, niveau 5, à partir de 1 Ko, HTML / CSS / JS / JSON / SVG, `gzip_vary` | les fichiers Angular et les réponses JSON sont du texte : 60 à 80 % de volume en moins, ce qui compte en 4G et sur le quota ngrok | DevTools : `Accept-Encoding` envoyé, `Content-Encoding: gzip` reçu, colonnes « transféré » et « taille » comparées |
| P3 | **Cache du navigateur** | `Cache-Control: public, max-age=31536000, immutable` sur JS/CSS à empreinte ; 7 jours sur images et polices ; `no-cache` sur `index.html` | après la première visite, le navigateur ne retélécharge plus l'application ; `index.html` toujours revalidé, donc une nouvelle version est vue immédiatement (les noms à empreinte changent) | DevTools au 2e chargement : « (memory cache) » / « (disk cache) » ; `curl.exe -skI …/main-XXXX.js` |
| P4 | Connexions persistantes vers l'API | `upstream` + `keepalive 16`, `proxy_http_version 1.1`, `Connection ""` | évite d'ouvrir une connexion TCP vers l'API à chaque requête | `amont=` plus faible dans le journal sous charge (étape 13) |
| P5 | HTTP/2 | `http2 on;` sur le port 443 | plusieurs fichiers sur une seule connexion, en-têtes compressés | colonne « Protocol » = `h2` dans les DevTools |
| P6 | Cache des descripteurs de fichiers | `open_file_cache` | évite de rouvrir les mêmes fichiers statiques sur le disque à chaque requête | — (décrit, non mesuré) |

Fait le 08/12/2026 : 🧪 `deploiement\scripts\verifier-performance.ps1` (sans droits administrateur) mesure P1 à P5 et
enregistre le résultat dans [`docs/preuves/performance.txt`](preuves/performance.txt) :

| Mesure | Résultat mesuré |
|---|---|
| P1 cache du proxy | `MISS` (`amont=0.008`, transmis à l'API) puis `HIT` ; temps côté serveur, moyenne sur 20 requêtes : **0,0 ms servi par le cache contre 7,5 ms jusqu'à l'API** (contournement par un en-tête `Authorization`, `cache=BYPASS`) ; `?x=<aléatoire>` → `HIT` ; délégations : `MISS` puis `HIT` |
| P2 gzip | `main-*.js` 405 822 → 119 287 octets (**−71 %**) ; `styles-*.css` 57 175 → 10 903 octets (**−81 %**) ; `index.html` (415 octets) non compressé, sous le seuil de 1 Ko |
| P3 cache navigateur | `index.html` : `no-cache` ; JS et CSS à empreinte : `public, max-age=31536000, immutable` ; images : `public, max-age=604800` |
| P4 keepalive | après 30 requêtes transmises à l'API : **1 seule connexion** Nginx → `127.0.0.1:8081`, réutilisée |
| P5 HTTP/2 | `HTTP/2.0` négocié (client .NET, certificat vérifié) ; `h2` aussi dans le navigateur (étape 4) |
| P6 `open_file_cache` | configuré, pas de mesure isolée |

À savoir pour les mesures :
- un `MISS` ne se voit qu'à la première requête d'une adresse ou après 10 min sans visite (`inactive=10m`) ; après
  60 s, l'état est `STALE` (copie servie pendant la mise à jour en arrière-plan). Supprimer le fichier du cache ne
  force pas de `MISS` sous Windows (Nginx garde le fichier ouvert) : le script reprend alors le dernier `MISS` du journal ;
- la base de production est presque vide : l'écart HIT / API grandira avec les vergers (à remesurer avec les données de
  démonstration, et sous charge à l'étape 13).

Reste pour le rapport (TP 5, partie 2.4) : captures des DevTools — colonne « Protocol » = `h2`, en-têtes
`Accept-Encoding` / `Content-Encoding`, tailles « transféré » / « ressource », et « (disk cache) » au second chargement.

**Contrôle** 📷 : MISS puis HIT visibles dans le journal et dans l'en-tête ; tableau « avant / après gzip » rempli ;
`h2` dans les DevTools.

---

## Étape 7 — Ouvrir l'accès depuis d'autres PC avec ngrok

ngrok crée un tunnel **sortant** entre le PC et Internet, et donne une adresse publique en HTTPS avec un certificat
reconnu par tous les navigateurs : un PC ou un téléphone sur un autre réseau (4G, autre Wi-Fi) ouvre l'application
sans rien installer, et le GPS fonctionne. C'est le « déploiement en ligne » facultatif des exigences.

> **Réalisé le 2026-12-08** — ngrok 3.39.13 (zip officiel, signature Authenticode « ngrok, Inc. » vérifiée) dans
> `C:\oliveconnect\outils\ngrok`. Domaine statique gratuit du compte :
> **`https://brentley-vasoinhibitory-together.ngrok-free.dev`**. Le tunnel tourne pour l'instant comme **processus
> de l'utilisateur** (`ngrok http http://127.0.0.1:8088 --inspect=false`, journal
> `C:\oliveconnect\logs\ngrok\ngrok-utilisateur.log`) : il s'arrête à la fermeture de session. Restent à faire en
> administrateur, sur place : le service (point 5) et l'ajout du domaine aux origines WebSocket (point 4).
> Preuves : [`docs/preuves/ngrok.txt`](preuves/ngrok.txt).

1. **Compte et domaine** (une seule fois) : compte gratuit ngrok, jeton d'authentification (secret, jamais dans git ni
   dans une discussion) enregistré par `ngrok config add-authtoken`, et domaine statique gratuit attribué au compte
   (tableau de bord → *Domains*). Rien à changer dans `nginx.conf` : l'hôte virtuel 3 accepte `*.ngrok-free.app`,
   `*.ngrok-free.dev` et `*.ngrok.app`.
2. **Installer ngrok** dans `C:\oliveconnect\outils\ngrok` (zip officiel), puis essai rapide :
   ```powershell
   ngrok http http://127.0.0.1:8088 --inspect=false     # le compte gratuit utilise son domaine statique
   ```
3. **Hôte virtuel Nginx pour ngrok** : déjà écrit à l'étape 3 (hôte virtuel 3). Il écoute sur `127.0.0.1:8088`, un port
   **réservé au tunnel** : il ne dépend pas de l'en-tête `Host` transmis par ngrok, il n'est pas joignable depuis le
   réseau, et il ne redirige pas vers HTTPS (le visiteur y est déjà, chez ngrok). `real_ip` remplace `127.0.0.1` par
   l'adresse du visiteur : la limitation de débit (S2) et les journaux restent justes.
4. **Origines du temps réel** : `ORIGINES_AUTORISEES` contient l'adresse ngrok (étape 2) ; sinon la connexion
   WebSocket des notifications est refusée depuis cette adresse. Redémarrer l'API après modification.
5. **ngrok en service Windows** : modèle sans secret [`deploiement/ngrok/ngrok.exemple.yml`](../deploiement/ngrok/ngrok.exemple.yml)
   (format `version: "3"`, point de terminaison `oliveconnect` → `http://127.0.0.1:8088`, interface d'inspection
   `web_addr: false` pour ne pas garder les mots de passe des requêtes en mémoire). En administrateur, d'abord arrêter
   le processus utilisateur, puis :
   ```powershell
   Get-Process ngrok -ErrorAction SilentlyContinue | Stop-Process
   pwsh -NoProfile -File deploiement\scripts\installer-ngrok.ps1 -Domaine brentley-vasoinhibitory-together.ngrok-free.dev
   ```
   Le script ([`installer-ngrok.ps1`](../deploiement/scripts/installer-ngrok.ps1)) relit le jeton sans l'afficher,
   écrit `C:\oliveconnect\secrets\ngrok.yml` (SYSTEM et administrateurs seulement), le valide (`ngrok config check`),
   installe et démarre le service, puis contrôle `/` → 200, `/api/public/vergers` → 200, `/actuator/health` → 403
   par Internet. Le tunnel repart seul au redémarrage du PC. [`ngrok-ouvrir.ps1`](../deploiement/scripts/ngrok-ouvrir.ps1)
   / [`ngrok-fermer.ps1`](../deploiement/scripts/ngrok-fermer.ps1) n'ouvrent l'accès extérieur que pendant les
   démonstrations et les tests.
6. **Points d'attention du plan gratuit** :
   - au premier accès depuis un navigateur, ngrok affiche une **page d'avertissement** : cliquer « Visit Site » une fois ;
   - le plan gratuit a des **quotas mensuels** (requêtes et volume) : les consulter dans le tableau de bord ; le test de
     charge (étape 13) se fait donc sur le réseau local, **pas** par ngrok ; gzip et le cache du navigateur (étape 6)
     économisent ce quota ;
   - l'application devient joignable depuis Internet : mots de passe forts pour tous les comptes, pas de données de
     démonstration à mots de passe connus en production, tunnel fermé en dehors des démonstrations ;
   - l'interface d'inspection de ngrok (`http://127.0.0.1:4040`) est **désactivée** : elle conserverait le corps des
     requêtes, donc les mots de passe ; le dépannage passe par `ngrok-access.log` de Nginx et le journal de ngrok.
7. Noter la décision 1 (HTTPS) comme tranchée dans `docs/05-decisions.md` : mkcert sur le réseau local, ngrok pour
   l'accès extérieur.

**Contrôle** 📷 : depuis un PC connecté à **un autre réseau** (partage de connexion 4G d'un téléphone) :
`https://<domaine>.ngrok-free.app` → connexion d'un agriculteur, envoi d'une photo de 5 Mo, notification reçue en
direct (WebSocket), « Ma position » sur un téléphone en 4G ; `…/actuator/health` → `403`. Dans
`C:\oliveconnect\logs\nginx\ngrok-access.log`, l'adresse affichée est celle du visiteur, pas `127.0.0.1`.

---

## Étape 8 — Pare-feu

> **Préparé le 2026-12-08, à lancer en administrateur** — script
> [`configurer-pare-feu.ps1`](../deploiement/scripts/configurer-pare-feu.ps1). Constat sur le serveur : pare-feu
> **désactivé** pour les profils « Privé » et « Domaine » (actif seulement en « Public », profil actuel du Wi-Fi), et
> l'écouteur Oracle `TNSLSNR.EXE` ouvert sur toutes les adresses au port 8081. Sur un réseau déclaré privé, tout port
> ouvert du PC était donc joignable.

```powershell
pwsh -NoProfile -File deploiement\scripts\configurer-pare-feu.ps1 -ReseauPrive
```

1. Pare-feu actif sur les trois profils, entrées bloquées par défaut, sorties permises (ngrok, tuiles de carte).
2. `-ReseauPrive` : le Wi-Fi de la démonstration est déclaré « Privé ».
3. Groupe de règles « OliveConnect », recréé à chaque lancement :
   - **autoriser** TCP 80 et 443, profil Privé seulement, **pour `nginx.exe` uniquement** ;
   - **bloquer**, tous profils, TCP 8081 (API), 8088 (entrée du tunnel), 27017 (MongoDB), 4040 (ngrok), 9090
     (Prometheus), 3000 (Grafana), 9115 (sondes), 9182 (mesures Windows). Ces services écoutent déjà sur `127.0.0.1` ; une règle de
     blocage l'emporte sur toute autorisation : deuxième barrière, qui couvre aussi l'écouteur Oracle sur 8081.

ngrok n'a besoin d'**aucune** règle entrante (tunnel sortant) : l'accès public ne dépend pas du pare-feu.

**Contrôle** : depuis un autre PC du réseau, `Test-NetConnection 192.168.1.52 -Port 443` réussit, `-Port 8081`,
`-Port 8088`, `-Port 4040` et `-Port 27017` échouent.

---

## Étape 9 — Sauvegardes

> **Réalisé le 2026-12-08** (sauf la tâche planifiée, à créer en administrateur) :
> - `mongodump` avec le compte `oliveconnect` de l'API (comme la sauvegarde de 3 h) : réussi, rôles des séries
>   temporelles compris ;
> - [`tester-restauration.ps1 -NouvelleSauvegarde`](../deploiement/scripts/tester-restauration.ps1) : sauvegarde par le
>   compte `sauvegarde`, restauration dans `oliveconnect_restauration`, **20 collections identiques** (documents et
>   index, séries temporelles comprises), base de restauration supprimée — preuve :
>   [`docs/preuves/sauvegarde.txt`](preuves/sauvegarde.txt). La base de production est encore presque vide : relancer
>   le script avant le rapport, quand elle contiendra des données ;
> - [`copier-sauvegardes.ps1`](../deploiement/scripts/copier-sauvegardes.ps1) : copie vers `D:\oliveconnect-copies`
>   (autre volume ; un disque externe ou OneDrive protégerait aussi d'une panne du PC : `-Destination`), 30 jours
>   gardés, configuration **sans secret** ; journal dans `C:\oliveconnect\logs\sauvegardes\`. Tâche à 3 h 30 :
>   `pwsh -NoProfile -File deploiement\scripts\copier-sauvegardes.ps1 -InstallerTache` (administrateur).
> - Attention : il ne reste que **6 Go libres sur C:** (base, sauvegardes, journaux, cache de Nginx).

1. Vérifier la sauvegarde existante : page Supervision → « Sauvegarder maintenant » → un fichier
   `oliveconnect-AAAAMMJJ-HHMMSS` et son `.photos.zip` apparaissent ; `SupervisionControllerTest` passe enfin.
   `mongodump` passe par l'adresse de l'API (compte `oliveconnect`, `readWrite` suffit pour sauvegarder sa base) ;
   le compte `sauvegarde` sert aux restaurations.
2. **Copie hors du serveur** : script `copier-sauvegardes.ps1` (`robocopy`) lancé par une tâche planifiée à 3 h 30
   vers un disque externe ou un dossier synchronisé (OneDrive / Google Drive) ; 30 jours gardés de ce côté.
3. **Sauvegarde de la configuration** : le même script copie `nginx.conf` et ses fichiers inclus, `ngrok.yml`, les
   fichiers des services et le certificat dans un dossier protégé (`ngrok.yml`, les services et la clé du certificat
   contiennent des secrets : jamais dans git).
4. **Test de restauration** (à faire une fois, avec captures pour le rapport) :
   ```powershell
   mongorestore --uri "<adresse du compte sauvegarde>" --gzip --archive=C:\oliveconnect\sauvegardes\<fichier> `
     --nsFrom "oliveconnect.*" --nsTo "oliveconnect_restauration.*"
   ```
   puis comparer le nombre de documents de quelques collections entre `oliveconnect` et `oliveconnect_restauration`,
   et supprimer la base de restauration.

**Contrôle** 📷 : une sauvegarde de la nuit est présente sur le serveur **et** sur la copie externe ; la restauration
donne les mêmes nombres de documents.

---

## Étape 10 — Journaux

> **Réalisé le 2026-12-08** (sauf la tâche planifiée, à créer en administrateur). Rotation testée sur une copie de
> Nginx lancée à part (port 18080) : renommage, `nginx -s reopen`, nouvelles lignes dans un fichier neuf, aucune ligne
> perdue, compression après 2 jours, suppression après 30 jours. Analyse : [`docs/preuves/journaux.txt`](preuves/journaux.txt).

| Journal | Emplacement | Rotation |
|---|---|---|
| API | `C:\oliveconnect\logs\api\oliveconnect.log` | Spring Boot : 10 Mo par fichier, 30 jours, 1 Go au plus (étape 1) |
| Services WinSW (API, Nginx, supervision) | `C:\oliveconnect\logs\{api,nginx,supervision}\service\` | `roll-by-size` de WinSW (5 à 10 Mo, 4 à 8 fichiers) |
| Nginx, par hôte virtuel : `local-`, `ngrok-`, `defaut-access.log`, `local-` / `ngrok-error.log`, `error.log` | `C:\oliveconnect\logs\nginx\` | [`tourner-journaux-nginx.ps1`](../deploiement/scripts/tourner-journaux-nginx.ps1), tâche planifiée à 0 h 05 |
| Tunnel ngrok | `C:\oliveconnect\logs\ngrok\ngrok.log` | niveau `info`, quelques lignes par connexion |
| Sauvegardes (copie) | `C:\oliveconnect\logs\sauvegardes\copie-AAAAMMJJ.log` | un fichier par jour |
| Grafana | `C:\oliveconnect\logs\supervision\grafana\` | Grafana, 30 jours |
| Imports | collection `imports` | index TTL de 180 jours (déjà fait) |

**Rotation de Nginx** (Windows n'a pas logrotate) : chaque nuit à 0 h 05, le script renomme les `*.log` en
`<nom>-AAAAMMJJ.log`, puis `nginx -s reopen` fait rouvrir les journaux par le processus maître ; Nginx a continué à écrire
dans le fichier renommé jusque-là, donc aucune ligne n'est perdue. Les journaux de plus de 2 jours sont compressés en
`.zip` (~90 % de gain), ceux de plus de 30 jours supprimés. Trace dans `C:\oliveconnect\logs\nginx\rotation.txt`.

```powershell
pwsh -NoProfile -File deploiement\scripts\tourner-journaux-nginx.ps1 -InstallerTache     # administrateur, une fois
```

**Lecture** : [`analyser-journaux.ps1`](../deploiement/scripts/analyser-journaux.ps1) `[-Jours 7]` résume, par entrée
(local, ngrok, défaut) : statuts, erreurs 5xx, refus 429, taux de réussite du cache, temps de réponse moyen et 95e
centile, adresses les plus actives, chemins refusés (on y voit les essais sur `/.env`, `/.git/config`, `/actuator/`).
Recherches rapides :

```powershell
Select-String "statut=5\d\d" C:\oliveconnect\logs\nginx\local-access.log          # erreurs serveur
Select-String "statut=429"   C:\oliveconnect\logs\nginx\*-access.log               # limitation déclenchée
```

**Contrôle** : après une nuit, un fichier `local-access-AAAAMMJJ.log` existe et `local-access.log` repart de zéro.

---

## Étape 11 — Taux de disponibilité (sondes Prometheus)

> **Changement par rapport à la première version du plan** : Uptime Kuma est remplacé par **blackbox_exporter**, l'outil
> de sondes de Prometheus. Raisons : une seule chaîne de supervision (Prometheus + Grafana, déjà nécessaire à l'étape 12)
> au lieu de deux ; sondes et tableaux **décrits dans des fichiers du dépôt** (visibles sur GitHub, rejouables) au lieu
> d'être cliqués dans une interface ; pas de compte supplémentaire à créer ni d'application Node.js à maintenir ; moins
> de place sur C:, déjà presque plein.
>
> **Réalisé le 2026-12-08** en processus de l'utilisateur (essai) ; services Windows à installer en administrateur
> (étape 12, `installer-supervision.ps1`). blackbox_exporter 0.30.0, somme SHA-256 vérifiée.

1. [`deploiement/supervision/blackbox.yml`](../deploiement/supervision/blackbox.yml) : modules `https_site` (HTTPS,
   certificat vérifié avec la racine mkcert), `https_ngrok` (en-tête `ngrok-skip-browser-warning`, sinon la sonde lit la
   page d'avertissement, et présence de `<app-root` dans la page), `sante_api` (`"status":"UP"`), `tcp`.
2. Sondes déclarées dans [`prometheus.yml`](../deploiement/supervision/prometheus.yml), toutes les 30 s (ngrok : 60 s,
   pour le quota) :
   - `https://oliveconnect.local/` et `https://oliveconnect.local/api/public/vergers` (Nginx → API → MongoDB) ;
   - `https://brentley-vasoinhibitory-together.ngrok-free.dev/` (accès public) ;
   - `http://127.0.0.1:8081/actuator/health` ; MongoDB `127.0.0.1:27017` (TCP) ;
   - expiration des certificats : `probe_ssl_earliest_cert_expiry` (local : 2029 ; ngrok : géré par ngrok).
3. Taux de disponibilité = `avg_over_time(probe_success[24h|7d|30d]) * 100`, affiché par le tableau Grafana
   « OliveConnect — Disponibilité » (page d'accueil de Grafana) : pourcentages 24 h / 7 j / 30 j, frise des pannes,
   temps de réponse des sondes, jours avant expiration des certificats.
4. **Essai de panne** (administrateur, avec captures) : `Stop-Service oliveconnect-api` 2 minutes → la frise passe au
   rouge pour l'API et `/api/public/vergers`, l'alerte `ApiAbsente` se déclenche, la carte publique reste servie depuis
   le cache de Nginx (`STALE`, étape 6), `Start-Service oliveconnect-api` → retour au vert, le pourcentage baisse.

**Contrôle** 📷 : les 5 sondes à 1 dans Prometheus (`/targets`) — **vérifié** ; le tableau « Disponibilité » affiche les
pourcentages.

---

## Étape 12 — Consommation des ressources (Prometheus + Grafana)

> **Réalisé le 2026-12-08** en processus de l'utilisateur ; services Windows à installer en administrateur. Versions :
> Prometheus 3.16.0, windows_exporter 0.32.2, Grafana 13.4.0 (OSS), sommes SHA-256 vérifiées. Prometheus et Grafana
> stockent leurs données sur **D:** (C: n'a plus que 2 % d'espace libre). Les 8 cibles sont « up » et chaque requête
> des trois tableaux renvoie des séries (sauf le 95e centile, voir 4).

1. **windows_exporter** (`127.0.0.1:9182`) : processeur, mémoire, disques, réseau, état des services (`nginx`,
   `oliveconnect-api`, `MongoDB`, `ngrok` et ceux de la supervision), processeur et mémoire par programme (`nginx`,
   `java`, `mongod`, `ngrok`, `prometheus`, `grafana`).
2. **Prometheus** (`127.0.0.1:9090`) avec [`prometheus.yml`](../deploiement/supervision/prometheus.yml) :
   `oliveconnect-api` → `127.0.0.1:8081/actuator/prometheus` toutes les 15 s (directement, sans Nginx), `windows`,
   sondes de l'étape 11 ; conservation **30 jours ou 5 Go** ; règles d'alerte
   [`regles.yml`](../deploiement/supervision/regles.yml) : site indisponible, API absente, MongoDB indisponible,
   processeur > 85 % pendant 5 min, disque C: < 10 %, erreurs 5xx, certificat à moins de 30 jours. Elles s'affichent
   dans Prometheus (`/alerts`) et dans Grafana ; pas d'envoi par courriel (pas de serveur de messagerie).
3. **Grafana** (`127.0.0.1:3000`, [`custom.ini`](../deploiement/supervision/grafana/custom.ini)) : pas d'inscription, pas
   d'accès anonyme, pas de télémétrie ; mot de passe `admin` tiré au hasard dans
   `C:\oliveconnect\secrets\grafana-admin.txt` (jamais dans git). Source de données et tableaux **provisionnés** depuis
   le dépôt ([`provisioning/`](../deploiement/supervision/grafana/provisioning),
   [`tableaux/`](../deploiement/supervision/grafana/tableaux)) : rien à cliquer, identiques après réinstallation.
4. **Tableaux de bord** (dossier « OliveConnect ») :
   - « Disponibilité » (étape 11) ;
   - « Serveur » : jauges processeur / mémoire / espace libre sur C:, services Windows, courbes processeur et mémoire
     (total et par programme), réseau, espace libre par disque ;
   - « API » : état, durée depuis le démarrage, requêtes par seconde par statut, temps de réponse moyen / 95e centile /
     maximum, routes les plus lentes, temps des commandes MongoDB, mémoire Java, ramasse-miettes, processeur et
     threads, avertissements et erreurs des journaux. Le **95e centile** demande l'histogramme des temps de réponse,
     ajouté dans `application.yml` (`percentiles-histogram`, test `MesuresPrometheusTest`) : il apparaît après le
     prochain `construire.ps1`.
5. **Services Windows** (administrateur) :
   ```powershell
   pwsh -NoProfile -File deploiement\scripts\installer-supervision.ps1
   ```
   [`installer-supervision.ps1`](../deploiement/scripts/installer-supervision.ps1) copie et valide la configuration
   (`promtool`, `blackbox --config.check`), crée le mot de passe de Grafana, installe les services WinSW
   `windows_exporter`, `blackbox_exporter`, `prometheus`, `grafana` (démarrage automatique différé) et contrôle les cibles.
6. `ADRESSE_GRAFANA` vaut `http://127.0.0.1:3000/d/oliveconnect-serveur` dans le modèle du service de l'API : le lien
   « Ouvrir Grafana » de la page Supervision apparaît après `installer-api.ps1 -Reinstaller`. Grafana n'est **pas**
   publié par Nginx ni par ngrok, et le pare-feu (étape 8) bloque 3000, 9090, 9115 et 9182.

**Contrôle** 📷 : les cibles sont « UP » dans Prometheus (`/targets`) ; les tableaux se remplissent.

---

## Étape 13 — Test de charge (k6)

1. Script `deploiement/k6/test-charge.js` : montée à **100 utilisateurs simultanés** en 30 s, palier de 2 min ; chaque
   utilisateur se connecte (comptes de test), ouvre la carte publique, la carte de la collecte sur une zone, la liste
   des demandes et une recherche de comptes.
2. Seuils : 95 % des requêtes en moins de 1 s, aucune au-delà de 10 s, moins de 1 % d'erreurs.
3. Lancer depuis un **autre PC du réseau local** vers `https://192.168.1.52` (jamais par ngrok : quotas du plan
   gratuit), en regardant Grafana pendant le test. Les 100 utilisateurs simulés partagent l'adresse du PC de test :
   ajouter cette adresse dans le bloc `geo $exempte_limitation` (`192.168.1.60 1;`), recharger, puis **retirer la ligne
   après le test**.
4. Garder le résumé de k6, une capture de Grafana pendant le test et le nombre de `cache=HIT` du journal Nginx sur la
   période (effet de P1 sous charge).

**Contrôle** 📷 : seuils respectés ; résultats recopiés dans le rapport (exigence « 100 connexions, moins de 10 s »).

---

## Étape 14 — Documentation, rapport et livrables

1. Compléter le dossier `deploiement/` (fichiers ci-dessus, sans secret) et `deploiement/README.md` : schéma
   d'architecture, tableau des mesures S1 à S7 et P1 à P6 avec un lien vers la ligne de configuration correspondante.
2. Écrire `docs/08-deploiement.md` : prérequis, installation pas à pas, variables, ngrok, mise à jour, restauration,
   supervision, dépannage (port 8081 pris, `nginx -t` en échec, service qui ne démarre pas, certificat refusé, page
   d'avertissement ngrok, WebSocket refusé si l'adresse manque dans `ORIGINES_AUTORISEES`, violation CSP).
3. Ranger les preuves dans `docs/preuves/` (captures et sorties de `verifier-securite.ps1` /
   `verifier-performance.ps1`), **sans** jeton, mot de passe ni donnée personnelle visible.
4. Mettre à jour `docs/05-decisions.md` (décisions 1, 18 et la ligne Supervision de « Environnement et outils »).
5. **Livrable GitHub** : commit, push de `feature/deploiement`, pull request, puis **fusion dans la branche
   principale avant la remise**, pour que le correcteur voie `deploiement/nginx/` sur la page d'accueil du dépôt
   `https://github.com/majdch22/OliveConnect`. Vérifier en navigation privée que les fichiers s'affichent.
6. **Livrable rapport (Google Classroom)** : mettre à jour les sections 10 et 11 du rapport avec ce qui a **réellement**
   été fait, et y faire figurer :
   - l'**URL GitHub** du dépôt et le lien direct vers `deploiement/nginx/` ;
   - les **choix d'architecture** : Nginx en proxy inverse unique, API et MongoDB sur `127.0.0.1`, hôtes virtuels,
     ngrok pour l'accès en ligne, services Windows ;
   - la **justification** de chaque mesure de sécurité (S1 à S4 au minimum) et de performance (P1 à P3 au minimum),
     reprise des tableaux des étapes 5 et 6 ;
   - les **preuves et captures des tests** (étapes 3 à 7, 9, 11 à 13) ;
   - retirer les points « reste à faire » réglés.
   Exporter en PDF et déposer sur Classroom.

**Contrôle** : un camarade suit `docs/08-deploiement.md` sur un autre PC sans aide ; le lien GitHub du rapport ouvre
bien la configuration Nginx.

---

## Étape 15 — Répétition de la soutenance

- [ ] Redémarrer le PC : MongoDB, API, Nginx, ngrok, windows_exporter, blackbox_exporter, Prometheus, Grafana repartent seuls.
- [ ] Depuis un téléphone sur le Wi-Fi : connexion avec chaque profil, déclaration avec « Ma position », photo.
- [ ] Depuis un PC sur un **autre réseau** : `https://<domaine>.ngrok-free.app`, connexion, notification en direct.
- [ ] Parcours complet : déclaration → validation → planification → départ → livraison → pesée → clôture.
- [ ] Page Supervision : composants au vert, sauvegarde de la nuit présente, lien Grafana.
- [ ] Démonstration des mesures en direct : `verifier-securite.ps1` (301, 429, 403, en-têtes) et
      `verifier-performance.ps1` (gzip, MISS → HIT).
- [ ] Grafana (« Disponibilité », « Serveur », « API ») et Prometheus (`/targets`, `/alerts`) ouverts dans des onglets.
- [ ] Données de démonstration chargées, comptes et mots de passe imprimés pour le jury.
- [ ] Après la soutenance : `ngrok-fermer.ps1`.

---

## Conformité aux exigences et aux TP

### Exigences d'hébergement du projet

| Exigence | Où dans ce plan | Preuve pour le rapport |
|---|---|---|
| Serveur web Nginx (ou Apache) | étapes 0 et 3 | `nginx -v`, service Windows, `nginx -t` |
| Nginx en **proxy inverse** vers l'application | étape 3 (`upstream`, `proxy_pass`, `/api/`, `/ws`) | requêtes de l'API visibles dans le journal Nginx avec `amont=` |
| Déploiement **local** | étapes 2 à 4 (`https://192.168.1.52`, `https://oliveconnect.local`) | capture sur un téléphone du réseau |
| Déploiement **en ligne** (facultatif) | étape 7 (ngrok) | capture depuis un réseau 4G |
| **≥ 3 mesures de sécurité** configurées et justifiées | étape 5 : S1 TLS + redirection, S2 limitation de débit, S3 masquage de la signature, S4 fichiers sensibles (+ S5 à S7) | `docs/preuves/securite.txt` + captures |
| **≥ 3 mesures de performance** configurées et justifiées | étape 6 : P1 cache du proxy, P2 gzip, P3 cache navigateur (+ P4 à P6) | `docs/preuves/performance.txt` + captures DevTools |
| Fichiers de configuration du serveur web sur **GitHub** | arborescence `deploiement/nginx/`, étape 14.5 | URL du dépôt |
| **Rapport** sur Classroom : URL GitHub, architecture, justification des mesures, preuves et captures | étape 14.6 | PDF déposé |

### TP 5 — Installation et configuration de Nginx

| Partie du TP | Repris dans le projet |
|---|---|
| 1. Installation Windows, maître / workers, `nginx.pid`, `stop` / `quit` / `reload`, `-t` | 3.1 (manipulations), 3.4 (service arrêté par `quit`, `recharger-nginx.ps1` qui fait `-t` avant `reload`) |
| 2.1 Contextes global / events / http / server / location | 3.2 (`nginx.conf` commenté par contexte) |
| 2.2 Port non standard, page d'accueil | port interne `127.0.0.1:8088` pour ngrok ; page d'accueil = application Angular |
| 2.3 `log_format` avec `$request_time` | 3.2 (format `oliveconnect`), 10 (exploitation) |
| 2.4 Gzip vérifié dans les DevTools | 6 (P2, comparaison avec et sans) |
| 3.1–3.2 Plusieurs hôtes virtuels, racines et journaux dédiés | 3.2 (4 hôtes virtuels, journaux `local-`, `ngrok-`, `defaut-`) |
| 3.3 Fichier `hosts` | 3.3 (`oliveconnect.local`) |
| 3.4 Page 404 personnalisée avec code 404 conservé | 3.2 et 3.4 (`error_page`, `/erreurs/`, `internal`) |
| 3.5 `default_server` | 3.3 (hôte virtuel 0, `return 444`) |

### TP 6 — Sécurité, performance et proxy inverse

| Partie du TP | Repris dans le projet |
|---|---|
| 1. PHP / FastCGI, `cgi.fix_pathinfo`, formulaire protégé contre XSS | **non applicable** (API Java derrière `proxy_pass`) ; principe équivalent : `try_files $uri =404`, seuls `/api/` et `/ws` transmis, XSS couvert par Angular + CSP (étape 5) |
| 2.1 Masquage de la signature | S3 |
| 2.2 `limit_req_zone` / `limit_req`, `rate` et `burst`, test du déclenchement | S2 (deux zones, code 429 choisi au lieu de 503) |
| 2.3 Fichiers cachés et sensibles interdits | S4 |
| 2.4 Zone protégée par `allow` / `deny`, code retourné | S5 (`/actuator/`, 403) |
| 3. Proxy inverse, `proxy_cache_path`, `proxy_cache`, `proxy_cache_valid`, `$upstream_cache_status`, MISS / HIT | 3.2 et P1 (`/api/public/`, en-tête `X-Cache-Statut`, champ `cache=` du journal) |

---

## Points à trancher en équipe

| Sujet | Proposition |
|---|---|
| PC serveur | celui qui sera présent à la soutenance, branché sur secteur |
| Compte ngrok | un seul compte d'équipe ; le jeton reste sur le PC serveur, jamais dans git ni dans une discussion |
| Réseau de la soutenance | même Wi-Fi pour le serveur et les téléphones ; sinon tout le monde passe par l'adresse ngrok |
| Copie hors serveur | disque externe ou dossier synchronisé (qui le fournit ?) |
| Durée du cache de la carte publique | 60 s proposé ; à raccourcir si l'équipe juge le retard gênant |
| Cache Caffeine dans l'API (étape 1.4) | facultatif, seulement si le temps le permet |
| Transactions (décision 2) | replica set à un nœud : à faire à l'étape 2 si le temps le permet |
