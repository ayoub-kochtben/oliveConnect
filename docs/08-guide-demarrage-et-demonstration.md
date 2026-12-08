# Guide : démarrer OliveConnect et montrer le déploiement

Toutes les commandes se lancent dans **PowerShell 7** (`pwsh`), depuis le dossier du projet :

```powershell
cd D:\A_Craeted\faiza\OliveConnect
```

« (admin) » = PowerShell ouvert avec **clic droit → Exécuter en tant qu'administrateur**. Depuis une fenêtre `cmd`
administrateur, préfixer par `pwsh -NoProfile -File` (sinon le `.ps1` s'ouvre dans le Bloc-notes).

Adresses :

| Quoi | Adresse | Qui peut l'ouvrir |
|---|---|---|
| Site, réseau local | https://oliveconnect.local (sur le serveur) ou https://192.168.1.52 | le serveur, les PC et téléphones du même Wi-Fi |
| Site, accès public | https://brentley-vasoinhibitory-together.ngrok-free.dev | tout le monde, quand le tunnel est ouvert |
| Grafana | http://127.0.0.1:3000 | le serveur seulement |
| Prometheus | http://127.0.0.1:9090 (`/targets`, `/alerts`) | le serveur seulement |

---

## 1. Une seule fois : terminer l'installation (admin)

À faire une fois, dans cet ordre. Ensuite **tout redémarre seul avec Windows** : il n'y a plus rien à lancer chaque jour.

```powershell
Get-Process ngrok -ErrorAction SilentlyContinue | Stop-Process          # arrête le tunnel lancé à la main
pwsh -NoProfile -File deploiement\scripts\installer-ngrok.ps1 -Domaine brentley-vasoinhibitory-together.ngrok-free.dev
pwsh -NoProfile -File deploiement\scripts\installer-api.ps1 -Reinstaller -DomaineNgrok brentley-vasoinhibitory-together.ngrok-free.dev
pwsh -NoProfile -File deploiement\scripts\installer-supervision.ps1
pwsh -NoProfile -File deploiement\scripts\configurer-pare-feu.ps1 -ReseauPrive
pwsh -NoProfile -File deploiement\scripts\copier-sauvegardes.ps1 -InstallerTache
pwsh -NoProfile -File deploiement\scripts\tourner-journaux-nginx.ps1 -InstallerTache
```

Pour avoir le 95e centile des temps de réponse dans Grafana, reconstruire l'API une fois (admin, ~3 min) :

```powershell
pwsh -NoProfile -File deploiement\scripts\construire.ps1
```

**Libérer de la place sur C:** : il ne reste que ~2 % (4 Go). Vider la corbeille, `cleanmgr`, déplacer des fichiers
personnels sur D:. En dessous de 10 %, l'alerte « DisquePresquePlein » reste allumée.

---

## 2. Chaque jour : démarrer et vérifier

Allumer le PC, ouvrir une session, attendre 1 à 2 minutes (démarrage différé de la supervision), puis :

```powershell
pwsh -NoProfile -File deploiement\scripts\etat-serveur.ps1
```

Tout doit être vert (« OK »). Si un service est rouge (admin) :

```powershell
Start-Service MongoDB, oliveconnect-api, nginx                    # l'application
Start-Service windows_exporter, blackbox_exporter, prometheus, grafana   # la supervision
```

**Si l'étape 1 n'est pas encore faite** (pas de droits administrateur), MongoDB, l'API et Nginx sont déjà des services
et démarrent seuls ; lancer à la main le tunnel et la supervision (fenêtre normale) :

```powershell
Start-Process C:\oliveconnect\outils\ngrok\ngrok.exe -ArgumentList 'http','http://127.0.0.1:8088','--inspect=false','--log','C:\oliveconnect\logs\ngrok\ngrok-utilisateur.log' -WindowStyle Hidden
Start-Process C:\oliveconnect\outils\windows_exporter\windows_exporter.exe -ArgumentList '--web.listen-address=127.0.0.1:9182','--collectors.enabled=cpu,memory,logical_disk,net,os,service,system,process' -WindowStyle Hidden
Start-Process C:\oliveconnect\outils\blackbox_exporter\blackbox_exporter.exe -ArgumentList '--config.file=C:\oliveconnect\supervision\blackbox.yml','--web.listen-address=127.0.0.1:9115' -WindowStyle Hidden
Start-Process C:\oliveconnect\outils\prometheus\prometheus.exe -ArgumentList '--config.file=C:\oliveconnect\supervision\prometheus.yml','--storage.tsdb.path=D:\oliveconnect\data\prometheus','--storage.tsdb.retention.time=30d','--web.listen-address=127.0.0.1:9090' -WorkingDirectory C:\oliveconnect\supervision -WindowStyle Hidden
Start-Process D:\oliveconnect\outils\grafana\bin\grafana.exe -ArgumentList 'server','--homepath','D:\oliveconnect\outils\grafana','--config','D:\oliveconnect\outils\grafana\conf\custom.ini' -WorkingDirectory D:\oliveconnect\outils\grafana -WindowStyle Hidden
```

Arrêter ces copies manuelles : `Get-Process ngrok, windows_exporter, blackbox_exporter, prometheus, grafana* | Stop-Process`.

---

## 3. Ouvrir et fermer l'accès public (ngrok)

Après l'étape 1, ngrok est un service (admin) :

```powershell
pwsh -NoProfile -File deploiement\scripts\ngrok-ouvrir.ps1      # avant la démonstration
pwsh -NoProfile -File deploiement\scripts\ngrok-fermer.ps1      # après : le site reste disponible sur le Wi-Fi
```

Au premier accès depuis un navigateur, ngrok affiche une page d'avertissement : cliquer **Visit Site** (une fois).
Le site local, Grafana et Prometheus ne dépendent pas de ngrok.

---

## 4. Démonstration (≈ 20 minutes)

Préparer : un navigateur sur le serveur avec quatre onglets (le site, Grafana « Disponibilité », Grafana « API »,
Prometheus `/alerts`), une fenêtre PowerShell (admin), un téléphone en **4G** (Wi-Fi coupé). Lancer `etat-serveur.ps1`
avant de commencer.

### 4.1 Architecture (1 min)
Schéma du plan (`docs/07-plan-deploiement.md`, « Vue d'ensemble ») : navigateur → **Nginx** (80/443, et 127.0.0.1:8088
pour ngrok) → API Spring Boot sur **127.0.0.1:8081** → MongoDB sur **127.0.0.1:27017**. Seul Nginx est exposé.

```powershell
Get-NetTCPConnection -State Listen | Where-Object LocalPort -in 80,443,8081,8088,27017,9090,3000 | Sort-Object LocalPort | Format-Table LocalAddress, LocalPort
```
→ seuls 80 et 443 écoutent sur `0.0.0.0` ; tout le reste sur `127.0.0.1` (l'entrée `::` 8081 est Oracle, bloquée par le pare-feu).

### 4.2 Nginx : configuration et cycle de vie (TP 5) (2 min)
```powershell
C:\oliveconnect\outils\nginx\nginx.exe -p C:/oliveconnect/outils/nginx/ -t        # configuration valide
pwsh -NoProfile -File deploiement\scripts\recharger-nginx.ps1                      # (admin) rechargement à chaud
```
Montrer les fichiers sur GitHub : `deploiement/nginx/nginx.conf` (4 hôtes virtuels), `securite-entetes.conf`, `proxy-api.conf`.

### 4.3 HTTPS (1 min)
- Ouvrir `http://oliveconnect.local` → redirigé vers **https**, cadenas sans avertissement.
- DevTools (F12) → Network → colonne **Protocol** = `h2` (HTTP/2).

### 4.4 Les 7 mesures de sécurité (4 min)
```powershell
pwsh -NoProfile -File deploiement\scripts\verifier-securite.ps1
```
→ 37 vérifications, toutes **OK** (TLS 1.0/1.1 refusés, HSTS, 429 après 6 connexions, `Server: nginx` sans version,
`/.env` et `/.git/config` → 403, `/actuator` → 403 depuis le réseau, hôte inconnu → connexion fermée, CSP, 7 Mo → 413).
Le faire voir aussi « en vrai » :
- navigateur : `https://oliveconnect.local/.env` → page **403** d'OliveConnect ;
- connexion avec un mauvais mot de passe 7 fois de suite → page **« Trop de requêtes »** (429). Attendre 1 minute ensuite.

### 4.5 Les mesures de performance (3 min)
```powershell
pwsh -NoProfile -File deploiement\scripts\verifier-performance.ps1
```
→ cache **MISS puis HIT**, temps servi par le cache vs par l'API, gzip (taille avant/après), `Cache-Control`,
connexions persistantes, HTTP/2. Dans DevTools : en-tête `X-Cache-Statut: HIT` sur `/api/public/vergers`,
`Content-Encoding: gzip`, « (disk cache) » au second chargement.

### 4.6 Accès public par ngrok (2 min)
Sur le téléphone en 4G : `https://brentley-vasoinhibitory-together.ngrok-free.dev` → Visit Site → l'application,
connexion, carte. Puis sur le serveur :
```powershell
Get-Content C:\oliveconnect\logs\nginx\ngrok-access.log -Tail 5
```
→ l'adresse affichée est celle du téléphone (opérateur), pas `127.0.0.1`. Montrer que `…/actuator/health` → 403 depuis le téléphone.

### 4.7 Pare-feu (1 min, depuis un autre PC du Wi-Fi)
```powershell
Test-NetConnection 192.168.1.52 -Port 443     # True
Test-NetConnection 192.168.1.52 -Port 8081    # False
Test-NetConnection 192.168.1.52 -Port 27017   # False
```

### 4.8 Sauvegarde et restauration (2 min)
```powershell
pwsh -NoProfile -File deploiement\scripts\tester-restauration.ps1 -NouvelleSauvegarde
Get-ChildItem C:\oliveconnect\sauvegardes, D:\oliveconnect-copies\base
```
→ sauvegarde, restauration dans une base à part, **toutes les collections identiques**, base d'essai supprimée ; la
sauvegarde automatique de 3 h et sa copie de 3 h 30.

### 4.9 Journaux (1 min)
```powershell
pwsh -NoProfile -File deploiement\scripts\analyser-journaux.ps1
```
→ statuts, 429, cache, temps de réponse, chemins refusés (`/.env`, `/actuator`…) : les essais d'attaque sont visibles.

### 4.10 Grafana : disponibilité et ressources (4 min)
Ouvrir **http://127.0.0.1:3000** — utilisateur `admin`, mot de passe :
```powershell
Get-Content C:\oliveconnect\secrets\grafana-admin.txt      # ne pas montrer à l'écran
```
Dossier **OliveConnect** :
- **Disponibilité** (page d'accueil) : pourcentages 24 h / 7 j / 30 j par sonde (site local, carte publique, ngrok,
  API, MongoDB), frise des pannes, temps de réponse, jours avant expiration des certificats ;
- **Serveur** : processeur, mémoire, espace disque, services Windows en vert, processeur et mémoire par programme ;
- **API** : requêtes par seconde par statut, temps de réponse (moyen, 95e centile), routes les plus lentes,
  commandes MongoDB, mémoire Java, ramasse-miettes.

Prometheus : **http://127.0.0.1:9090/targets** (toutes les cibles « UP ») et **/alerts** (7 règles).

### 4.11 Essai de panne (3 min, admin) — le moment fort
```powershell
Stop-Service oliveconnect-api
```
Pendant 2 minutes, montrer :
- le site : les pages qui appellent l'API affichent la page **50x** d'OliveConnect, mais la **carte publique reste
  servie** depuis le cache de Nginx (`X-Cache-Statut: STALE`) ;
- Grafana « Disponibilité » : la frise passe au **rouge** pour l'API et `/api/public/vergers` ;
- Prometheus `/alerts` : **ApiAbsente** passe de *pending* à *firing*.

```powershell
Start-Service oliveconnect-api
```
→ retour au vert en ~30 s, le pourcentage de disponibilité a baissé : c'est ce qu'il mesure.

### 4.12 Fin
```powershell
pwsh -NoProfile -File deploiement\scripts\ngrok-fermer.ps1     # (admin) fermer l'accès public
```

---

## 5. En cas de problème

| Symptôme | Vérifier | Corriger |
|---|---|---|
| Site injoignable | `Get-Service nginx` ; `C:\oliveconnect\logs\nginx\error.log` | (admin) `Start-Service nginx` |
| Page 50x partout | `curl.exe http://127.0.0.1:8081/actuator/health` ; `C:\oliveconnect\logs\api\oliveconnect.log` | (admin) `Restart-Service oliveconnect-api` |
| API ne démarre pas | `Get-Service MongoDB` | (admin) `Start-Service MongoDB`, puis l'API |
| ngrok ne répond pas | `C:\oliveconnect\logs\ngrok\ngrok.log` | (admin) `ngrok-ouvrir.ps1` ; quota gratuit dans le tableau de bord ngrok |
| Grafana vide | http://127.0.0.1:9090/targets | (admin) `Restart-Service prometheus, grafana` |
| Téléphone du Wi-Fi bloqué | réseau « Privé » ? `Get-NetConnectionProfile` | (admin) `configurer-pare-feu.ps1 -ReseauPrive` |
| L'adresse IP a changé | `ipconfig` | fixer l'IP dans la box ; `installer-nginx.ps1 -AdresseIp <nouvelle>` |
