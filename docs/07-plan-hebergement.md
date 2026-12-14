# OliveConnect — Plan d'hébergement (module Administration et sécurité des serveurs Web)

> Rédigé le 08/12/2026, après lecture de `Projet_OliveConnect_ING_INFO.docx` (section V),
> `Exigences_Hebergement_Projet.pdf`, `TP5AdminServ.pdf` et `TP6AdminServ2026.pdf`.
> Objectif : rester **au plus près des TP 5 et TP 6**, en remplaçant uniquement le backend PHP/FastCGI
> du TP 6 par notre API Spring Boot.
>
> **Décision du groupe (08/12/2026) : Nginx en local + ngrok pour l'accès public.**
> Cela couvre à la fois le « déploiement local » (obligatoire) et le « déploiement en ligne »
> (optionnel) demandés par `Exigences_Hebergement_Projet.pdf`.

---

## 1. État des lieux (08/12/2026)

### Ce qui est prêt
| Élément | État |
|---|---|
| Backend Spring Boot 4.0 — 28 contrôleurs, 41 services, 18 repositories, 21 entités `@Document` | ✅ |
| Frontend Angular 22 + Tailwind — 9 espaces | ✅ |
| Tests backend : **198 tests, 0 échec** (`./mvnw test`, 1 min 35) | ✅ |
| Tests frontend : 21 fichiers `.spec.ts` | ✅ |
| Imports automatiques planifiés avec contrôle de conformité | ✅ |
| Sauvegardes `mongodump` planifiées (3 h, conservation 7 jours) | ✅ |
| Page de supervision (services, sauvegardes, erreurs, utilisateurs) | ✅ |
| Nginx 1.30.6 installé (`C:\nginx-1.30.6`) | ✅ |

**Verdict travail : les 5 fonctionnalités du tableau de l'énoncé sont couvertes (minimum demandé : 4).**
Le code est en état d'être déployé.

### Ce qui manque pour cette partie
| # | Manque | Criticité |
|---|---|---|
| H1 | **Aucune configuration Nginx** dans le dépôt | 🔴 c'est le livrable du module |
| H2 | Aucun test de charge (~100 connexions simultanées, < 10 s) | 🟠 exigence de qualité à prouver |
| H3 | MongoDB en **standalone** → décision 2 (transactions) inactive | 🟠 à assumer ou à corriger |
| H4 | Prometheus / Grafana « à confirmer au déploiement » | 🟡 décision 18 |
| H5 | `origines-autorisees` encore figé sur `http://localhost:4200` | 🔴 **casse le temps réel derrière ngrok** |

---

## 2. Architecture cible — Nginx + ngrok

```
Internet  ──►  https://xxxx.ngrok-free.app        (TLS terminé par ngrok, certificat valide)
                        │
                        ▼
               agent ngrok (poste local)
                        │  HTTP en clair vers 127.0.0.1:80
                        ▼
┌───────────────────────────────────────────────────┐
│  NGINX 1.30.6  — passerelle / proxy inverse       │
│                                                   │
│  real_ip        ← rétablit la vraie IP du client  │
│  /              → fichiers statiques Angular      │
│  /api/          → proxy_pass 127.0.0.1:8081       │
│  /api/public/   → proxy_pass + proxy_cache        │
│  /ws            → proxy_pass + Upgrade            │
│  /actuator/     → allow <IP réelle> ; deny all    │
└───────────────────────────────────────────────────┘
         │                          │
         ▼                          ▼
  dist/.../browser          API Spring Boot :8081
                                    │
                                    ▼
                            MongoDB :27017
```

Le poste reste joignable en local sur `http://oliveconnect.local` : **la démonstration locale
obligatoire ne dépend pas d'ngrok**, ce qui évite de dépendre du réseau le jour de la soutenance.

### ⚠️ Les cinq pièges d'ngrok (à traiter avant tout le reste)

| # | Piège | Conséquence | Correctif |
|---|---|---|---|
| N1 | 🔴 **`allow 127.0.0.1; deny all;` ouvre `/actuator/` au monde entier** | Tout le trafic ngrok sort du tunnel depuis 127.0.0.1 : la règle censée tout bloquer **autorise tout le monde**. C'est l'inverse de l'effet recherché | Module `realip` : `set_real_ip_from 127.0.0.1; real_ip_header X-Forwarded-For; real_ip_recursive on;` |
| N2 | 🔴 **Le rate limiting devient un seau unique** | `limit_req_zone $binary_remote_addr` voit une seule IP (le tunnel) : **un seul visiteur peut faire bloquer tous les autres**, et un attaquant est noyé dans le trafic légitime | Même correctif N1 : une fois `realip` actif, `$binary_remote_addr` redevient la vraie IP |
| N3 | 🔴 **Le temps réel ne se connecte pas** | `origines-autorisees` vaut `http://localhost:4200` ; STOMP depuis le domaine ngrok est refusé → aucune notification | `ORIGINES_AUTORISEES=https://xxxx.ngrok-free.app` au lancement de l'API |
| N4 | 🟠 **Le `default_server` du TP 5 rejette ngrok** | L'en-tête `Host` est le domaine ngrok, pas `oliveconnect.local` : l'hôte virtuel par défaut le rejette | Ajouter le domaine ngrok au `server_name`, ou lancer `ngrok http 80 --host-header=rewrite` |
| N5 | 🟡 **URL aléatoire + page d'avertissement** (offre gratuite) | L'URL change à chaque redémarrage (→ N3 à refaire) et une page interstitielle s'affiche au premier accès | Lancer le tunnel **une seule fois** avant la démonstration, et noter l'URL. Un domaine statique ngrok supprime les deux |

> N1 et N2 sont les deux points à mettre en avant dans le rapport : ils montrent qu'on a compris
> *pourquoi* `allow/deny` et `limit_req` reposent sur l'identité réelle du client, et pas seulement
> comment les écrire. C'est exactement la différence entre recopier le TP et l'avoir compris.

---

## 3. Sécurité (exigence : ≥ 3 — nous en présentons 9)

### 3.1 Les mesures du TP 6, reprises telles quelles

| # | Mesure | Directive | Origine | Application à OliveConnect |
|---|---|---|---|---|
| S1 | Masquage de la signature logicielle | `server_tokens off;` | TP 6 §2.1 | L'en-tête `Server:` ne révèle plus la version : plus de ciblage de CVE |
| S2 | Limitation de débit | `limit_req_zone` + `limit_req ... burst=` | TP 6 §2.2 | **Zone stricte sur `/api/connexion`** (porte d'entrée JWT, cible de force brute). Complète le compteur d'échecs applicatif (décision 10) : défense en profondeur |
| S3 | Blocage des fichiers cachés et sensibles | `location ~ /\.` → `deny all;` | TP 6 §2.3 | Fichiers cachés, logs, fichiers de configuration |
| S4 | Restriction réseau d'une zone sensible | `allow` / `deny` | TP 6 §2.4 | Sur **`/actuator/`**, pas sur `/administration` — voir l'avertissement ci-dessous. **Dépend de N1** |

> ⚠️ **Ne pas appliquer S4 à `/administration` ni `/api/administration`.** L'énoncé exige que
> l'administrateur puisse se connecter **à distance** (section V), et c'est tout l'intérêt d'ngrok.
> Ces routes sont déjà protégées applicativement (JWT + rôle R3, couvert par `SecuriteTest`).
> La zone qui mérite `allow/deny`, c'est `/actuator/`, qui expose des informations serveur.

### 3.2 XSS — ce que demande le TP 6 §1.5

Le TP demande que les données saisies soient « réaffichées de manière sécurisée ». Nous n'avons pas
de PHP, mais nous avons trois niveaux de défense à présenter, **dont deux déjà en place et vérifiés** :

| # | Niveau | État | Ce qu'on montre |
|---|---|---|---|
| S5 | **Échappement automatique d'Angular** | ✅ **déjà acquis** | Angular échappe toute interpolation `{{ }}` selon le contexte. Vérification faite sur tout `frontend/src/app` : **aucun `innerHTML`, aucun `bypassSecurityTrust`, aucun `DomSanitizer`**. Le seul moyen d'introduire une XSS dans Angular est précisément de contourner l'échappement — ce que le code ne fait nulle part. C'est l'équivalent exact du « réaffichage sécurisé » demandé par le TP |
| S6 | **Validation des photos aux octets de signature** | ✅ **déjà acquis** | `PhotoSignalementService` reconnaît le format **aux premiers octets** (magic bytes JPEG/PNG/WebP), pas à l'extension ni au `Content-Type` annoncé. Un `.svg` contenant un `<script>` — vecteur classique de XSS stockée par upload — est donc **rejeté**. La photo est ensuite renvoyée avec son `Content-Type` explicite et `Cache-Control: no-store` |
| S7 | **En-têtes de sécurité HTTP** | ⬜ à ajouter dans Nginx | `Content-Security-Policy`, `X-Content-Type-Options: nosniff`, `X-Frame-Options: DENY`, `Referrer-Policy` |

> 💡 **L'argument fort pour le rapport.** Le jeton JWT est stocké dans **`localStorage`**
> (`authentification.service.ts:64`). Une faille XSS ne volerait donc pas qu'un affichage : elle
> volerait **la session complète** de l'utilisateur, avec son rôle. C'est ce qui justifie d'empiler
> trois défenses au lieu d'une, et c'est exactement le raisonnement « défense en profondeur » que la
> question 4 du TP 6 attend.

> ⚠️ **Attention en écrivant la CSP** : `Permissions-Policy` doit **autoriser** `geolocation=(self)`.
> Le signalement d'alerte repose sur le GPS du navigateur (décision 1) ; une politique trop stricte
> casserait une fonctionnalité notée.

### 3.3 Mesures supplémentaires (au-delà du TP)

| # | Mesure | Directive | Contre quoi |
|---|---|---|---|
| S8 | Limitation du nombre de connexions simultanées par IP | `limit_conn_zone` + `limit_conn` | Complète S2 : S2 limite le *débit*, S8 limite les *connexions ouvertes* |
| S9 | Délais d'attente courts | `client_body_timeout`, `client_header_timeout`, `send_timeout` | Slowloris : saturer le serveur avec des requêtes volontairement lentes |
| S10 | Taille maximale du corps de requête | `client_max_body_size 6m;` | Sert aussi la fonction (photos 5 Mo, décision 15) : un fichier énorme est refusé par Nginx **avant** d'atteindre l'API |
| S11 | Interception des erreurs du backend | `proxy_intercept_errors on;` | Évite qu'une trace Spring Boot parte au navigateur en cas de 500 |
| S12 | HTTPS | assuré par **ngrok** | Certificat **valide**, sans avertissement de navigateur |

> 💡 **ngrok résout la décision 1 mieux qu'un certificat auto-signé.** La décision 1 est « en attente »
> depuis le 24/11 avec la piste d'un certificat auto-signé sur l'IP — ce qui aurait affiché un
> avertissement de sécurité à chaque accès, et surtout **ce qui aurait compliqué la géolocalisation**
> (l'API GPS du navigateur exige un contexte sécurisé). ngrok fournit un certificat reconnu : le
> cadenas est vert, le GPS fonctionne, **la décision 1 se clôt**.
> Si vous voulez quand même montrer une configuration TLS écrite de votre main (le sujet cite
> « chiffrement SSL/TLS avec redirection HTTPS » en exemple), gardez en plus un écouteur `listen 443 ssl`
> local avec un certificat auto-signé : vous présentez alors les deux approches et leur compromis.

---

## 4. Performance et cache (exigence : ≥ 3)

| # | Mesure | Directive | Origine |
|---|---|---|---|
| P1 | Compression Gzip | `gzip on;` + `gzip_types` | TP 5 §2.4 |
| P2 | **Cache de proxy HTTP** | `proxy_cache_path` + `proxy_cache` + `proxy_cache_valid` | TP 6 §3 |
| P3 | Cache navigateur des fichiers statiques | `expires 1y;` + `immutable` | — |
| P4 | Connexions persistantes vers l'API | `upstream` + `keepalive` | — |

### 4.1 Le cache, en détail (c'est la partie à présenter)

**Périmètre : `/api/public/**` uniquement.**

> 🔴 **Le piège le plus dangereux de toute cette partie.** Ne mettez **jamais** `proxy_cache` sur
> `/api/` en entier. Toutes les routes sauf `/api/public/**`, `/api/connexion`, `/api/inscription`
> et `/api/mot-de-passe-oublie` sont authentifiées (`SecurityConfiguration.java:54-61`) et renvoient
> des données propres à l'utilisateur connecté. Un cache placé devant elles servirait **le tableau
> de bord de Salma à Mounir** : fuite de données entre comptes, et violation directe de l'exigence
> de l'énoncé (« les données de chaque agriculteur ne sont visibles que par les profils autorisés »).

**Le filet de sécurité à présenter**, qui transforme ce risque en argument :

```nginx
proxy_no_cache      $http_authorization;
proxy_cache_bypass  $http_authorization;
```

Toute requête portant un en-tête `Authorization` est exclue du cache, **même par erreur de
configuration**. Montrer ces deux lignes au correcteur prouve qu'on a identifié le risque et qu'on
l'a neutralisé par construction, au lieu de compter sur le périmètre choisi.

**Pourquoi `/api/public/**` est le bon candidat** — ce n'est pas un lot de consolation : c'est la
carte publique, l'écran le plus consulté du site, le seul ouvert aux visiteurs non authentifiés, et
celui qui interroge MongoDB en `$geoWithin` sur un index 2dsphere. C'est donc à la fois le plus
sollicité et le plus coûteux : exactement ce qu'un cache doit couvrir.

**Mise en œuvre, calquée sur le TP 6 §3 :**

| Élément | Valeur | Pourquoi |
|---|---|---|
| `proxy_cache_path` | `levels=1:2 keys_zone=oliveconnect:10m max_size=100m inactive=60m` | Zone mémoire partagée nommée, comme au TP |
| `proxy_cache_valid 200` | `3s` | **Même valeur qu'au TP 6** : rend la démonstration MISS → HIT identique à celle du cours |
| `log_format` | ajouter `$upstream_cache_status` | TP 6 §3.4 — c'est la preuve dans les logs |
| `add_header X-Cache-Status` | `$upstream_cache_status always;` | **En plus du TP** : rend MISS/HIT visible dans DevTools, donc démontrable en direct à l'oral |

**Scénario de démonstration :**
1. Premier appel à la carte publique → log `MISS`, `$request_time` élevé (requête géospatiale réelle)
2. Rechargement immédiat → log `HIT`, `$request_time` ≈ 0, en-tête `X-Cache-Status: HIT` dans DevTools
3. Attendre > 3 s → `EXPIRED` puis `MISS` : montre que `proxy_cache_valid` fait bien son travail
4. Se connecter, rappeler une route authentifiée → **aucun cache**, grâce à `proxy_no_cache`

> ⚠️ **Second piège : le rate limiting trop large.** Une `limit_req` sur tout `/api/` casserait
> l'application : à l'ouverture d'un espace, le frontend envoie plusieurs requêtes en rafale
> (tableau de bord, compteurs, notifications) et serait refusé en 503. Zone stricte sur
> `/api/connexion` ; si vous en voulez une sur `/api/`, prenez un débit large (30 r/s) avec un
> `burst` généreux.

---

## 5. Points techniques propres à OliveConnect

| Sujet | Directive | Pourquoi |
|---|---|---|
| Routage SPA Angular | `try_files $uri $uri/ /index.html;` | Sans ça, F5 sur `/collecte/demandes` renvoie 404 : c'est le routeur Angular qui gère l'URL. Même directive qu'au TP 6 §1.4, autre usage |
| WebSocket `/ws` | `proxy_http_version 1.1;` + `Upgrade` / `Connection "upgrade"` | Les notifications temps réel (STOMP, décision 13) ne passent pas sans la négociation d'Upgrade |
| Timeout WebSocket | `proxy_read_timeout 3600s;` sur `/ws` | Une connexion STOMP reste ouverte ; le défaut de 60 s la couperait en boucle |
| En-têtes d'origine | `X-Real-IP`, `X-Forwarded-For`, `X-Forwarded-Proto` | Sans eux l'API voit tout venir de 127.0.0.1 |
| Protocole vu par l'application | `X-Forwarded-Proto: https` derrière ngrok | Le frontend choisit `wss` ou `ws` selon `location.protocol` ; cohérence indispensable |

---

## 6. Plan de travail proposé

### Étape 1 — Préparer les artefacts (≈ 1 h)
- `cd frontend && npm run build` → `frontend/dist/oliveconnect-frontend/browser`
- `cd backend && ./mvnw clean package` → le `.jar`
- Créer un profil `prod` à partir de `dev` (sans les jeux de démonstration)

### Étape 2 — Nginx de base, esprit TP 5 (≈ 2 h)
- Créer `deploiement/nginx/` dans le dépôt (**les fichiers doivent être consultables sur GitHub — exigence**)
- `nginx.conf` structuré en contextes `global / events / http / server / location`
- `log_format` : IP, horodatage, méthode, URI, statut, taille, `$request_time`, `$upstream_cache_status`
- Hôte virtuel `oliveconnect.local` + fichier `hosts` Windows
- `default_server` explicite (TP 5 §3.5) — **attention au piège N4**
- Page 404 personnalisée (TP 5 §3.4), à harmoniser avec `frontend/src/app/features/erreurs`
- Valider avec `nginx -t`, recharger avec `nginx -s reload`

### Étape 3 — Proxy inverse et WebSocket (≈ 2 h)
- `upstream api { server 127.0.0.1:8081; keepalive 32; }`
- `/api/` et `/ws` comme en section 5
- **Recette** : démarrer une tournée côté chef d'équipe → l'agriculteur est notifié sans rechargement

### Étape 4 — ngrok et module realip (≈ 1 h) — **à faire avant la sécurité**
- `ngrok http 80 --host-header=rewrite`
- Configurer `set_real_ip_from` / `real_ip_header` (**pièges N1 et N2**)
- Relancer l'API avec `ORIGINES_AUTORISEES=https://xxxx.ngrok-free.app` (**piège N3**)
- **Vérification** : les logs Nginx doivent afficher de vraies IP publiques, pas `127.0.0.1`.
  Tant que ce n'est pas le cas, S2 et S4 sont inopérants

### Étape 5 — Sécurité (≈ 3 h)
- S1 à S4, puis S7 à S11
- **Preuves à capturer** : en-tête `Server` avant/après ; `503` au déclenchement du rate limiting
  (depuis **deux appareils différents**, pour prouver que les seaux sont bien séparés) ; `403` sur
  `/actuator/` depuis l'extérieur ; en-têtes de sécurité dans DevTools ; cadenas ngrok
- Vérifier que la géolocalisation fonctionne toujours (`Permissions-Policy`)

### Étape 6 — Performance et cache (≈ 2 h)
- P1 à P4, puis le scénario de démonstration de la section 4.1
- **Preuves** : DevTools avant/après Gzip ; logs `MISS` → `HIT` → `EXPIRED` ; `X-Cache-Status`

### Étape 7 — Supervision et sauvegardes (≈ 2 h)
- Trancher H4 : Prometheus/Grafana, ou page de supervision existante + `stub_status` Nginx.
  **La seconde option suffit à l'énoncé** et coûte une demi-journée de moins
- Rejouer **et restaurer** une sauvegarde : l'énoncé demande la sauvegarde, le rapport est bien plus
  convaincant s'il montre que la restauration fonctionne

### Étape 8 — Test de charge, H2 (≈ 2 h)
- k6 ou JMeter, ~100 utilisateurs simultanés sur la carte publique
- Objectif : **< 10 s** (exigence de l'énoncé)
- À lancer **deux fois, cache activé puis désactivé** : justification chiffrée de P2
- ⚠️ Tester **en local**, pas à travers ngrok : l'offre gratuite limite le débit et vous mesureriez
  le tunnel, pas votre serveur

### Étape 9 — Documentation et rapport (≈ 3 h)
- `deploiement/README.md` : déploiement, configuration serveur, gestion des comptes et droits (énoncé §V)
- Clore dans `docs/05-decisions.md` : décision 1 (HTTPS → ngrok) et décision 18 (supervision)
- Rapport Classroom : URL GitHub, architecture, justification des mesures, captures

---

## 7. Livrables

| Livrable | Où | Source |
|---|---|---|
| Configuration Nginx consultable | `deploiement/nginx/` sur GitHub | Exigences_Hebergement |
| URL du dépôt GitHub | Dans le rapport | Exigences_Hebergement |
| Rapport : architecture, justifications, captures | Google Classroom | Exigences_Hebergement |
| Procédure de déploiement + gestion des droits | `deploiement/README.md` | Énoncé §V |
| Sauvegardes et supervision opérationnelles | Déjà en place, à documenter | Énoncé §V |

---

## 8. Décisions restant à trancher

| # | Question | Recommandation |
|---|---|---|
| H3 | Activer le replica set MongoDB (décision 2) ? | **Oui si le temps le permet** : `rs.initiate()` + un redémarrage, et ça ferme un trou déjà documenté. Sinon l'assumer dans le rapport — mieux que le laisser découvrir |
| H4 | Prometheus/Grafana ou page existante ? | **Page existante + `stub_status`**, sauf si vous visez le bonus. L'énoncé ne nomme aucun outil |
| — | Domaine ngrok statique ? | **Recommandé** : supprime les pièges N3 et N5 (URL fixe, pas de page d'avertissement), et évite de reconfigurer l'API avant la soutenance |
| — | Garder un `listen 443 ssl` local en plus d'ngrok ? | **Oui si le temps le permet** : montre la maîtrise de la configuration TLS, qui figure en exemple dans le sujet |
| — | Nom de domaine local | `oliveconnect.local` (cohérent avec `site1.local` du TP 5) |
