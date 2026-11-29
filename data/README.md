# Sources externes simulées

Un sous-dossier par source. Le serveur lit les fichiers déposés ici à la fréquence réglée dans
**Administration › Paramètres › Imports**, contrôle chaque ligne, enregistre les lignes conformes, puis déplace le fichier
dans `archive/` (exclu de git). Le journal est visible dans **Administration › Imports**.

| Dossier | Système externe | Fichiers | Format |
|---|---|---|---|
| `referentiels/` | Référentiel de la coopérative | `varietes*.json`, `pressoirs*.json`, `ressources*.json`, `vergers*.json` | tableau JSON, clé = `code` |
| `meteo/` | Service météo | `meteo_AAAAMMJJ.csv` | `delegation;date;heure;temperature;pluieMm;humidite;ventKmh` |
| `maturite/` | Capteurs de maturité | `maturite_AAAAMMJJ.csv` | `codeVerger;date;heure;indice;capteur` |
| `pressoirs/` | Système du pressoir | `capacite*.json` | `[{ "codePressoir", "date", "maximumKg" }]` |

CSV : séparateur `;`, UTF-8, dates `jj/mm/aaaa`, heures `hh:mm`. JSON : dates `AAAA-MM-JJ`.

`exemples/` contient un fichier par source, avec quelques lignes volontairement fausses pour montrer le contrôle de
conformité. En développement, ils sont copiés dans les dossiers des sources au premier démarrage (journal vide), en
remplaçant `{{HIER}}` par la date d'hier et `{{JOUR+N}}` par la date dans N jours. On peut aussi les déposer depuis
**Administration › Imports › Sources et formats**.
