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
| 11 | Disponibilité (Uptime Kuma) | pourcentage de disponibilité, page d'état | 45 min |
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
   ngrok, Prometheus, windows_exporter, Grafana, Uptime Kuma et k6 sont installés plus tard, à leur étape.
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
`127.0.0.1:8081` : toujours écrire **`127.0.0.1:8081`** (Nginx, Prometheus, Uptime Kuma), jamais `localhost:8081`,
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
Captures pour le rapport (réutilisables pour le compte rendu du TP 5).

À retenir pour Windows : Nginx pour Windows n'utilise réellement **qu'un seul worker** et au plus **1024 connexions**
par worker (méthode `select`) ; la configuration en tient compte (`worker_processes 1;`).

### 3.2 Configuration du projet : fichiers et contextes (TP 5, parties 2 et 3)

La configuration est découpée en quatre fichiers versionnés dans `deploiement/nginx/` et copiés dans
`C:\oliveconnect\outils\nginx\conf\` par `installer.ps1`. Chaque directive est placée au contexte le plus haut où elle
a un sens, et commentée (le rapport reprend le schéma global → events → http → server → location).

**`nginx.conf`** — contextes global, `events`, `http` et les hôtes virtuels :

```nginx
# ── Contexte global ───────────────────────────────────────────────
worker_processes  1;                      # Nginx pour Windows : un seul worker traite les connexions
error_log  C:/oliveconnect/logs/nginx/error.log warn;
pid        logs/nginx.pid;

events {
    worker_connections  1024;             # plafond de Nginx pour Windows
}

http {
    include       mime.types;
    default_type  application/octet-stream;

    # ── Journal (TP 5 : IP, date, méthode, URI, statut, taille, durée ; TP 6 : état du cache) ──
    log_format oliveconnect '$remote_addr [$time_iso8601] "$request_method $request_uri $server_protocol" '
                            'statut=$status taille=$body_bytes_sent duree=$request_time '
                            'amont=$upstream_response_time cache=$upstream_cache_status hote=$host';

    # ── Sécurité commune (étape 5) ──
    server_tokens off;                    # « Server: nginx » sans numéro de version, pages d'erreur comprises
    client_max_body_size  6m;             # photos de 5 Mo, rien au-delà
    client_header_timeout 10s;            # coupe les clients trop lents (attaque « slowloris »)
    client_body_timeout   30s;
    send_timeout          30s;
    keepalive_timeout     30s;

    # ── Limitation de débit (étape 5) ──
    geo $exempte_limitation {             # adresses exemptées (PC du test de charge, étape 13), vide par défaut
        default 0;
    }
    map $exempte_limitation $cle_limitation {
        0 $binary_remote_addr;            # une zone par adresse IP cliente
        1 "";                             # clé vide = jamais limitée
    }
    limit_req_zone $cle_limitation zone=connexion:10m rate=10r/m;   # connexion, inscription, mot de passe oublié
    limit_req_zone $cle_limitation zone=api:10m       rate=10r/s;   # reste de l'API
    limit_req_status    429;              # au lieu de 503 par défaut : « trop de requêtes », pas « panne »
    limit_req_log_level warn;

    # ── Performance (étape 6) ──
    gzip              on;
    gzip_comp_level   5;
    gzip_min_length   1024;
    gzip_vary         on;
    gzip_proxied      any;
    gzip_types        text/css application/javascript application/json image/svg+xml text/plain application/xml;
    open_file_cache          max=1000 inactive=60s;
    open_file_cache_valid    120s;
    open_file_cache_errors   on;
    proxy_cache_path C:/oliveconnect/cache/nginx levels=1:2 keys_zone=cache_api:10m
                     max_size=100m inactive=10m use_temp_path=off;

    upstream api_oliveconnect {
        server 127.0.0.1:8081;
        keepalive 16;                     # connexions réutilisées vers l'API (pas de poignée de main TCP par requête)
    }
    map $http_upgrade $connexion_amont {  # WebSocket : « upgrade » ; sinon vide pour garder le keepalive
        default upgrade;
        ''      '';
    }

    # ── Hôte virtuel 0 : par défaut — IP inconnue ou nom non déclaré → connexion fermée sans réponse ──
    server {
        listen 80  default_server;
        listen 443 ssl default_server;
        server_name _;
        ssl_certificate     C:/oliveconnect/certificats/oliveconnect.pem;      # même certificat : voir 3.3
        ssl_certificate_key C:/oliveconnect/certificats/oliveconnect-key.pem;
        access_log C:/oliveconnect/logs/nginx/defaut-access.log oliveconnect;
        return 444;
    }

    # ── Hôte virtuel 1 : réseau local en HTTP → redirection permanente vers HTTPS ──
    server {
        listen 80;
        server_name oliveconnect.local 192.168.1.52 localhost;
        access_log C:/oliveconnect/logs/nginx/local-access.log oliveconnect;
        return 301 https://$host$request_uri;
    }

    # ── Hôte virtuel 2 : réseau local en HTTPS ──
    server {
        listen 443 ssl;
        http2 on;
        server_name oliveconnect.local 192.168.1.52 localhost;
        ssl_certificate     C:/oliveconnect/certificats/oliveconnect.pem;
        ssl_certificate_key C:/oliveconnect/certificats/oliveconnect-key.pem;
        ssl_protocols       TLSv1.2 TLSv1.3;
        ssl_session_cache   shared:SSL:10m;
        ssl_session_timeout 1h;
        access_log C:/oliveconnect/logs/nginx/local-access.log oliveconnect;
        error_log  C:/oliveconnect/logs/nginx/local-error.log warn;

        location /actuator/ {             # zone sensible : serveur lui-même seulement (TP 6, partie 2.4)
            allow 127.0.0.1;
            deny  all;
            proxy_pass http://api_oliveconnect;
        }
        include oliveconnect-commun.conf;
    }

    # ── Hôte virtuel 3 : accès extérieur par ngrok (étape 7) ──
    server {
        listen 127.0.0.1:8088;            # joignable seulement par l'agent ngrok de ce PC
        server_name <domaine>.ngrok-free.app;
        set_real_ip_from 127.0.0.1;       # seule source de confiance : l'agent ngrok
        real_ip_header   X-Forwarded-For; # vraie adresse du visiteur → limitation et journaux justes
        access_log C:/oliveconnect/logs/nginx/ngrok-access.log oliveconnect;
        error_log  C:/oliveconnect/logs/nginx/ngrok-error.log warn;

        location /actuator/ { deny all; } # jamais depuis Internet
        include oliveconnect-commun.conf;
    }
}
```

**`oliveconnect-commun.conf`** — ce que servent à l'identique le réseau local et ngrok :

```nginx
root  C:/oliveconnect/web;
index index.html;

# Pages d'erreur personnalisées, le code HTTP d'origine est conservé (TP 5, partie 3.4)
error_page 403 /erreurs/403.html;
error_page 404 /erreurs/404.html;
error_page 429 /erreurs/429.html;
error_page 500 502 503 504 /erreurs/50x.html;
location ^~ /erreurs/ {
    root C:/oliveconnect;
    internal;                             # inaccessibles en direct
}

# Fichiers cachés et sensibles : jamais servis (TP 6, partie 2.3)
location ~ /\.                                                { deny all; }
location ~* \.(log|ya?ml|env|ini|conf|cfg|bak|old|sql|map|pem|key)$ { deny all; }

# Interface Angular : toute route inconnue revient à index.html (routes côté navigateur)
location / {
    try_files $uri $uri/ /index.html;
}
location = /index.html {
    include securite-entetes.conf;
    add_header Cache-Control "no-cache" always;            # toujours revalidé : une mise à jour est vue tout de suite
}
location ~* \.(?:js|css)$ {                                # noms avec empreinte produits par ng build
    include securite-entetes.conf;
    add_header Cache-Control "public, max-age=31536000, immutable" always;
    try_files $uri =404;                                   # fichier absent → vraie 404, jamais index.html
}
location ~* \.(?:png|jpe?g|webp|svg|ico|woff2?|ttf)$ {
    include securite-entetes.conf;
    add_header Cache-Control "public, max-age=604800" always;   # 7 jours : ces noms ne sont pas tous versionnés
    try_files $uri =404;
}

# API : « ^~ » empêche les expressions régulières ci-dessus (.js, .png…) de capturer une adresse de l'API
location ^~ /api/ {
    limit_req zone=api burst=30 nodelay;
    include proxy-api.conf;

    # Points d'entrée publics sensibles : 10 requêtes par minute et par adresse
    location ~ ^/api/(connexion|administration/connexion|mot-de-passe-oublie|inscription)(/|$) {
        limit_req zone=connexion burst=5 nodelay;
        include proxy-api.conf;
    }
}

# Réponses publiques mises en cache par Nginx (TP 6, partie 3)
location ^~ /api/public/ {
    limit_req zone=api burst=30 nodelay;
    proxy_cache            cache_api;
    proxy_cache_valid      200 60s;       # carte publique : un retard de 60 s est acceptable
    proxy_cache_lock       on;            # une seule requête vers l'API quand plusieurs visiteurs manquent le cache
    proxy_cache_use_stale  error timeout updating http_500 http_502 http_503 http_504;  # API en panne → dernière copie
    proxy_cache_background_update on;
    proxy_ignore_headers   Cache-Control Expires;           # Spring Security envoie « no-cache, no-store »
    proxy_no_cache         $http_authorization;             # jamais une réponse liée à un compte
    proxy_cache_bypass     $http_authorization;
    add_header X-Cache-Statut $upstream_cache_status always;
    include proxy-api.conf;
}
location = /api/inscription/delegations {                  # liste fixe du formulaire d'inscription
    limit_req zone=api burst=30 nodelay;
    proxy_cache            cache_api;
    proxy_cache_valid      200 10m;
    proxy_ignore_headers   Cache-Control Expires;
    add_header X-Cache-Statut $upstream_cache_status always;
    include proxy-api.conf;
}

# Temps réel (WebSocket STOMP des notifications)
location /ws {
    proxy_pass         http://api_oliveconnect;
    proxy_http_version 1.1;
    proxy_set_header   Upgrade    $http_upgrade;
    proxy_set_header   Connection $connexion_amont;
    proxy_set_header   Host              $host;
    proxy_set_header   X-Forwarded-For   $remote_addr;
    proxy_set_header   X-Forwarded-Proto https;
    proxy_read_timeout 1h;
}
```

**`proxy-api.conf`** — le proxy inverse vers l'API :

```nginx
proxy_pass            http://api_oliveconnect;
proxy_http_version    1.1;
proxy_set_header      Connection "";               # active le keepalive vers l'amont
proxy_set_header      Host              $host;
proxy_set_header      X-Forwarded-For   $remote_addr;   # adresse réelle (après real_ip pour ngrok)
proxy_set_header      X-Forwarded-Proto https;          # le visiteur est toujours en HTTPS (443 ou ngrok)
proxy_connect_timeout 5s;
proxy_read_timeout    60s;
include               securite-entetes.conf;
```

**`securite-entetes.conf`** — en-têtes de sécurité :

```nginx
add_header X-Content-Type-Options "nosniff" always;
add_header X-Frame-Options        "DENY" always;
add_header Referrer-Policy        "no-referrer" always;
add_header Permissions-Policy     "geolocation=(self), camera=(self), microphone=()" always;
add_header Strict-Transport-Security "max-age=31536000" always;
add_header Content-Security-Policy "default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline'; img-src 'self' data: blob: https://*.tile.openstreetmap.fr; connect-src 'self' wss://$host; font-src 'self' data:; frame-ancestors 'none'; base-uri 'self'; form-action 'self'" always;
```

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
2. `recharger-nginx.ps1` : `nginx -p C:\oliveconnect\outils\nginx\ -t` puis, seulement si le test passe,
   `nginx -p … -s reload`.
3. Installer Nginx comme service avec WinSW (`nginx.xml`, arrêt **gracieux** par `nginx -s quit`, démarrage automatique).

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

1. Créer le certificat avec tous les noms du site :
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

À faire :
1. Copier la configuration de l'étape 3, lancer `recharger-nginx.ps1`.
2. Ouvrir l'application et la console du navigateur : **aucune violation CSP**. Si les styles critiques intégrés par
   Angular sont bloqués (gestionnaire `onload` refusé), mettre `"inlineCritical": false` dans
   `angular.json` → `optimization.styles` et reconstruire.
3. Écrire `verifier-securite.ps1`, qui rejoue les preuves et enregistre la sortie dans `docs/preuves/securite.txt` :
   ```powershell
   curl.exe -sI  http://192.168.1.52/                                   # S1 : 301
   curl.exe -skI https://192.168.1.52/                                  # S3, S7 : en-têtes
   1..10 | ForEach-Object { curl.exe -sk -o NUL -w "%{http_code} " -X POST https://192.168.1.52/api/connexion -H "Content-Type: application/json" --data "{}" }   # S2
   "/.env", "/test.log", "/x.yml" | ForEach-Object { curl.exe -sk -o NUL -w "$_ %{http_code}`n" "https://192.168.1.52$_" }   # S4 : 403
   curl.exe -sk -o NUL -w "%{http_code}" https://192.168.1.52/actuator/health   # S5 : 403 (adresse non locale)
   curl.exe -sk -o NUL -w "%{http_code}" https://localhost/actuator/health      # S5 : 200
   ```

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

À faire :
1. Comparer avec et sans gzip (TP 5) : mettre temporairement `gzip off;`, recharger, noter la taille transférée de
   `main-XXXX.js` et la `duree=` dans le journal ; remettre `gzip on;`.
2. Mesurer le cache du proxy (TP 6) : après chaque rechargement du cache (60 s), une requête `MISS`, puis des `HIT`.
3. Écrire `verifier-performance.ps1` (sortie dans `docs/preuves/performance.txt`) :
   ```powershell
   curl.exe -skI https://192.168.1.52/ -H "Accept-Encoding: gzip"          # P2 : Content-Encoding: gzip
   curl.exe -skI https://192.168.1.52/main-XXXX.js                          # P3 : max-age=31536000, immutable
   curl.exe -skI https://192.168.1.52/index.html                            # P3 : no-cache
   1..3 | ForEach-Object { curl.exe -sk -o NUL -w "%{time_total}s " -D - https://192.168.1.52/api/public/vergers | Select-String "X-Cache-Statut" }   # P1 : MISS puis HIT
   Get-Content C:\oliveconnect\logs\nginx\local-access.log -Tail 5         # cache=MISS / HIT et duree=
   ```

**Contrôle** 📷 : MISS puis HIT visibles dans le journal et dans l'en-tête ; tableau « avant / après gzip » rempli ;
`h2` dans les DevTools.

---

## Étape 7 — Ouvrir l'accès depuis d'autres PC avec ngrok

ngrok crée un tunnel **sortant** entre le PC et Internet, et donne une adresse publique en HTTPS avec un certificat
reconnu par tous les navigateurs : un PC ou un téléphone sur un autre réseau (4G, autre Wi-Fi) ouvre l'application
sans rien installer, et le GPS fonctionne. C'est le « déploiement en ligne » facultatif des exigences.

1. **Compte et domaine** (à faire par un membre de l'équipe, une seule fois) :
   - créer un compte gratuit sur ngrok.com ;
   - copier le **jeton d'authentification** (tableau de bord → *Your Authtoken*) ; c'est un secret ;
   - réserver le **domaine statique gratuit** (tableau de bord → *Domains*) : l'adresse
     `https://<domaine>.ngrok-free.app` ne changera plus ; la reporter dans `nginx.conf` (hôte virtuel 3) et dans
     `ORIGINES_AUTORISEES`.
2. **Installer ngrok** dans `C:\oliveconnect\outils\ngrok` (zip officiel, ou `winget install ngrok.ngrok`), puis :
   ```powershell
   ngrok config add-authtoken <JETON_NGROK>
   ngrok http --url=https://<domaine>.ngrok-free.app 127.0.0.1:8088     # essai rapide, arrêt par Ctrl+C
   ```
3. **Hôte virtuel Nginx pour ngrok** : déjà écrit à l'étape 3 (hôte virtuel 3). Il écoute sur `127.0.0.1:8088`, un port
   **réservé au tunnel** : il ne dépend pas de l'en-tête `Host` transmis par ngrok, il n'est pas joignable depuis le
   réseau, et il ne redirige pas vers HTTPS (le visiteur y est déjà, chez ngrok). `real_ip` remplace `127.0.0.1` par
   l'adresse du visiteur : la limitation de débit (S2) et les journaux restent justes.
4. **Origines du temps réel** : `ORIGINES_AUTORISEES` contient l'adresse ngrok (étape 2) ; sinon la connexion
   WebSocket des notifications est refusée depuis cette adresse. Redémarrer l'API après modification.
5. **ngrok en service Windows** : fichier `C:\oliveconnect\outils\ngrok\ngrok.yml` (copie de `ngrok.exemple.yml` avec le
   vrai jeton, jamais dans git) :
   ```yaml
   version: "2"
   authtoken: <JETON_NGROK>
   tunnels:
     oliveconnect:
       proto: http
       addr: 127.0.0.1:8088
       domain: <domaine>.ngrok-free.app
   ```
   ```powershell
   ngrok service install --config C:\oliveconnect\outils\ngrok\ngrok.yml
   ngrok service start
   ```
   Le tunnel repart seul au redémarrage du PC. Scripts `ngrok-ouvrir.ps1` / `ngrok-fermer.ps1`
   (`ngrok service start` / `stop`) pour n'ouvrir l'accès extérieur que pendant les démonstrations et les tests.
6. **Points d'attention du plan gratuit** :
   - au premier accès depuis un navigateur, ngrok affiche une **page d'avertissement** : cliquer « Visit Site » une fois ;
   - le plan gratuit a des **quotas mensuels** (requêtes et volume) : les consulter dans le tableau de bord ; le test de
     charge (étape 13) se fait donc sur le réseau local, **pas** par ngrok ; gzip et le cache du navigateur (étape 6)
     économisent ce quota ;
   - l'application devient joignable depuis Internet : mots de passe forts pour tous les comptes, pas de données de
     démonstration à mots de passe connus en production, tunnel fermé en dehors des démonstrations ;
   - l'interface d'inspection de ngrok, `http://127.0.0.1:4040` (sur le serveur seulement), montre chaque requête
     reçue par le tunnel : utile pour le dépannage et pour une capture du rapport.
7. Noter la décision 1 (HTTPS) comme tranchée dans `docs/05-decisions.md` : mkcert sur le réseau local, ngrok pour
   l'accès extérieur.

**Contrôle** 📷 : depuis un PC connecté à **un autre réseau** (partage de connexion 4G d'un téléphone) :
`https://<domaine>.ngrok-free.app` → connexion d'un agriculteur, envoi d'une photo de 5 Mo, notification reçue en
direct (WebSocket), « Ma position » sur un téléphone en 4G ; `…/actuator/health` → `403`. Dans
`C:\oliveconnect\logs\nginx\ngrok-access.log`, l'adresse affichée est celle du visiteur, pas `127.0.0.1`.

---

## Étape 8 — Pare-feu

```powershell
New-NetFirewallRule -DisplayName "OliveConnect HTTP"  -Direction Inbound -Protocol TCP -LocalPort 80  -Action Allow -Profile Private
New-NetFirewallRule -DisplayName "OliveConnect HTTPS" -Direction Inbound -Protocol TCP -LocalPort 443 -Action Allow -Profile Private
```

Le réseau Wi-Fi doit être déclaré « Privé » dans Windows. ngrok n'a besoin d'**aucune** règle entrante (tunnel sortant).
L'API (8081), MongoDB (27017), l'entrée du tunnel (8088), l'inspection ngrok (4040), Prometheus (9090), Grafana (3000)
et Uptime Kuma (3001) écoutent sur `127.0.0.1` : ils ne sont pas joignables depuis le réseau.

**Contrôle** : depuis un autre PC du réseau, `Test-NetConnection 192.168.1.52 -Port 443` réussit, `-Port 8081`,
`-Port 8088`, `-Port 4040` et `-Port 27017` échouent.

---

## Étape 9 — Sauvegardes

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

| Journal | Emplacement | Rotation |
|---|---|---|
| API | `C:\oliveconnect\logs\api\oliveconnect.log` | Spring Boot : 10 Mo par fichier, 30 jours (étape 1) |
| Service de l'API (WinSW) | `C:\oliveconnect\api\` | mode `roll-by-size` de WinSW |
| Nginx, par hôte virtuel : `local-`, `ngrok-`, `defaut-access.log`, `local-` / `ngrok-error.log`, `error.log` | `C:\oliveconnect\logs\nginx\` | script `tourner-journaux-nginx.ps1`, tâche planifiée à 0 h 05 : renomme en `*-AAAAMMJJ.log`, `nginx -s reopen`, supprime au-delà de 30 jours |
| Tunnel ngrok | interface `http://127.0.0.1:4040` | requêtes récentes, en mémoire |
| Imports | collection `imports` | index TTL de 180 jours (déjà fait) |

Lecture des journaux Nginx (format `oliveconnect` de l'étape 3) pour la supervision :

```powershell
Select-String "statut=5\d\d" C:\oliveconnect\logs\nginx\local-access.log          # erreurs serveur
Select-String "statut=429"   C:\oliveconnect\logs\nginx\*-access.log               # limitation déclenchée
Select-String "cache=HIT"    C:\oliveconnect\logs\nginx\local-access.log | Measure-Object   # efficacité du cache
```

**Contrôle** : après une nuit, un fichier `local-access-AAAAMMJJ.log` existe et `local-access.log` repart de zéro.

---

## Étape 11 — Taux de disponibilité (Uptime Kuma)

1. Installer Uptime Kuma (application Node.js) dans `C:\oliveconnect\outils\uptime-kuma`, l'exposer sur
   `127.0.0.1:3001`, et l'installer comme service WinSW.
2. Sondes, toutes les 60 s :
   - page d'accueil sur le réseau local `https://192.168.1.52/` (mot-clé attendu dans la page) ;
   - page d'accueil par ngrok `https://<domaine>.ngrok-free.app/`, avec l'en-tête `ngrok-skip-browser-warning: 1`
     (sinon la sonde lit la page d'avertissement de ngrok) ;
   - santé de l'API `http://127.0.0.1:8081/actuator/health` (mot-clé `UP`) ;
   - MongoDB : port TCP `127.0.0.1:27017` ;
   - date d'expiration du certificat HTTPS local.
3. Créer une **page d'état** « OliveConnect » (disponibilité sur 24 h, 7 jours et 30 jours) pour la soutenance.
4. Faire un essai de panne : arrêter le service de l'API 2 minutes, constater l'incident, la page `50x.html` côté
   navigateur, la carte publique **toujours servie depuis le cache** (`proxy_cache_use_stale`, étape 6), le redémarrage
   et la baisse du pourcentage. Captures pour le rapport.

**Contrôle** 📷 : les 5 sondes sont vertes (la sonde ngrok seulement quand le tunnel est ouvert) et la page d'état
affiche le pourcentage.

---

## Étape 12 — Consommation des ressources (Prometheus + Grafana)

1. **windows_exporter** (msi, service Windows) : processeur, mémoire, disque, réseau, services.
2. **Prometheus** (zip) avec `deploiement/prometheus/prometheus.yml` :
   - `oliveconnect-api` → `127.0.0.1:8081/actuator/prometheus` toutes les 15 s (directement, sans passer par Nginx) ;
   - `windows` → `127.0.0.1:9182` ;
   - conservation de 30 jours (`--storage.tsdb.retention.time=30d`), écoute sur `127.0.0.1:9090`, service WinSW.
3. **Grafana** (msi, service Windows) sur `127.0.0.1:3000`, mot de passe administrateur changé ; source de données
   Prometheus.
4. **Tableaux de bord** :
   - « Serveur » : processeur, mémoire, espace disque libre, réseau, état des services (MongoDB, API, Nginx, ngrok) ;
   - « API » : requêtes par seconde, temps de réponse (moyen et 95e centile), erreurs 4xx/5xx, mémoire Java,
     ramasse-miettes (et taux de réussite du cache Caffeine si l'étape 1.4 a été faite) ;
   - partir des tableaux publics « JVM (Micrometer) » (n° 4701) et « Windows exporter », puis exporter le JSON final
     dans `deploiement/grafana/`.
5. **Alertes Grafana** : processeur > 85 % pendant 5 min, disque libre < 10 %, API absente, erreurs 5xx en hausse
   (mêmes seuils que la page Supervision).
6. Renseigner `ADRESSE_GRAFANA` : le lien « Ouvrir Grafana » apparaît dans la page Supervision. Grafana n'est **pas**
   publié par Nginx ni par ngrok : il se consulte sur le serveur.

**Contrôle** 📷 : les deux cibles sont « UP » dans Prometheus (`/targets`) ; les tableaux se remplissent.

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

- [ ] Redémarrer le PC : MongoDB, API, Nginx, ngrok, Prometheus, Grafana, Uptime Kuma repartent seuls.
- [ ] Depuis un téléphone sur le Wi-Fi : connexion avec chaque profil, déclaration avec « Ma position », photo.
- [ ] Depuis un PC sur un **autre réseau** : `https://<domaine>.ngrok-free.app`, connexion, notification en direct.
- [ ] Parcours complet : déclaration → validation → planification → départ → livraison → pesée → clôture.
- [ ] Page Supervision : composants au vert, sauvegarde de la nuit présente, lien Grafana.
- [ ] Démonstration des mesures en direct : `verifier-securite.ps1` (301, 429, 403, en-têtes) et
      `verifier-performance.ps1` (gzip, MISS → HIT).
- [ ] Uptime Kuma, Grafana et l'inspection ngrok (`127.0.0.1:4040`) ouverts dans trois onglets.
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
