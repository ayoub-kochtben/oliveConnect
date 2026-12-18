# OliveConnect

**A web platform that coordinates the olive harvest of an olive-growers' cooperative in Sfax, Tunisia.** It follows a
harvest from the moment a farmer declares it to the weighing of each skip at the oil mill.

Farmers, the collection manager, harvest team leaders, the logistics manager, oil-mill managers and the administrator
each get their own space. Changes reach everyone in real time.

> 2nd-year computer engineering project (Big Data Databases · J2EE · Web Server Administration), academic year 2026-2027.

![Home page](docs/captures/01-public-accueil.jpg)

---

## Features

| Role | What they can do |
|---|---|
| **Visitor** | Discover the cooperative, see the public orchard map, apply for membership |
| **Farmer** | Manage orchards, declare a harvest (planned or urgent), track each request step by step, report ripeness, rain or pests with GPS position |
| **Collection manager** | Review requests (urgent first), plan rounds with a team, a mill and available resources, handle field alerts, see the 7-day workload and the live map |
| **Team leader** | See today's round, check resources before departure, follow each orchard, deliver to the mill, report a problem |
| **Oil-mill manager** | Receive skips (weight, fill rate, acidity, quality grade), publish daily capacity, dashboard, CSV export |
| **Logistics manager** | Weekly resource calendar (tractors, skips, workers, equipment), unavailability and replacements, equipment stock and orders |
| **Administrator** | Validate or reject sign-ups, manage accounts, reference data (varieties, mills, quality grades), scheduled imports, business settings, server monitoring |

Also included: real-time notifications (WebSocket / STOMP), simulated SMS messages, a guided tour on first login,
scheduled imports of weather, ripeness sensor and mill-capacity files, and automatic ripeness alerts.

---

## Screenshots

### Public pages

| Sign-in | Sign-up |
|---|---|
| ![Sign-in](docs/captures/04-public-connexion.jpg) | ![Sign-up](docs/captures/03-public-inscription.jpg) |

### Farmer

| Home | Orchards |
|---|---|
| ![Farmer home](docs/captures/10-agriculteur-accueil.jpg) | ![Orchards](docs/captures/11-agriculteur-vergers.jpg) |
| **Harvest requests** | **Declare a harvest** |
| ![Requests](docs/captures/12-agriculteur-demandes.jpg) | ![Declare a harvest](docs/captures/13-agriculteur-declarer-recolte.jpg) |

### Collection manager

| Dashboard | Harvest requests |
|---|---|
| ![Collection dashboard](docs/captures/20-collecte-accueil.jpg) | ![Requests to review](docs/captures/21-collecte-demandes.jpg) |
| **Plan a round** | **Field alerts** |
| ![Plan a round](docs/captures/22-collecte-planifier-tournee.jpg) | ![Alerts](docs/captures/24-collecte-alertes.jpg) |

### Team leader, oil mill and logistics

| Team leader: today's round | Oil mill: reception |
|---|---|
| ![Team leader](docs/captures/30-chef-equipe-aujourdhui.jpg) | ![Mill reception](docs/captures/40-pressoir-reception.jpg) |
| **Logistics: home** | **Logistics: resource calendar** |
| ![Logistics home](docs/captures/50-logistique-accueil.jpg) | ![Resource calendar](docs/captures/51-logistique-calendrier.jpg) |

### Administrator

| Dashboard | Sign-up review |
|---|---|
| ![Admin dashboard](docs/captures/61-admin-accueil.jpg) | ![Sign-ups](docs/captures/62-admin-inscriptions.jpg) |
| **Data imports** | **Server monitoring** |
| ![Imports](docs/captures/65-admin-imports.jpg) | ![Monitoring](docs/captures/66-admin-supervision.jpg) |

All 32 screenshots are in [`docs/captures`](docs/captures/README.md).

---

## Tech stack

| Layer | Technology |
|---|---|
| Backend | Spring Boot 4 (Java 21, Maven), Spring Security + JWT, WebSocket STOMP, Actuator / Micrometer |
| Database | MongoDB 9: geospatial indexes, aggregation pipelines, time-series collections, three-node replica set `rs0` |
| Frontend | Angular 22 (standalone components, signals), Tailwind CSS 4, Leaflet, mobile-first |
| Deployment | Nginx (HTTPS, HTTP/2, cache, rate limiting, security headers), ngrok, Windows services |
| Monitoring | Prometheus, Grafana, windows_exporter, blackbox_exporter |

## Repository layout

| Folder | Content |
|---|---|
| `backend/` | Spring Boot API: Controller / Service / Repository / Entity layers |
| `frontend/` | Angular application |
| `data/` | Simulated external sources (JSON / CSV) loaded by the scheduled imports |
| `deploiement/` | Nginx, ngrok, Prometheus and Grafana configuration, PowerShell install and check scripts |
| `docs/` | Specification, architecture, decisions, UML diagrams, wireframes, reports and screenshots |

---

## Getting started

### Prerequisites
- Java 21 (`JAVA_HOME` must point to a JDK 21 or later)
- Node.js 22.22+ or 24.15+
- MongoDB 9
- Maven is not needed: the project uses the Maven Wrapper (`mvnw`).

### 1. Start the API (http://localhost:8081)

By default the API connects to the replica set `rs0` (ports 27018-27020, see `deploiement/scripts/replicaset-installer.ps1`).
To use a single local MongoDB instead, set `MONGO_URI`:

```powershell
cd backend
$env:MONGO_URI = "mongodb://localhost:27017/oliveconnect"   # optional: single local MongoDB
.\mvnw spring-boot:run
```

On first start, the `dev` profile fills the database with demo data: accounts, orchards, requests, rounds, mills and
resources.

### 2. Start the web app (http://localhost:4200)

```powershell
cd frontend
npm install        # first time only
npm start
```

`/api` and `/ws` are proxied to the API. If port 8081 is already in use (often by Oracle), set the same `PORT_API`
variable (for example `8082`) in both terminals.

### Demo accounts (`dev` profile only)

| Role | Login |
|---|---|
| Farmer | `98123412` |
| Collection manager | `salma.chaabane@oliveconnect.tn` |
| Team leader | `karim.trabelsi@oliveconnect.tn` |
| Logistics manager | `rim.gharbi@oliveconnect.tn` |
| Oil-mill manager | `fethi.ayadi@oliveconnect.tn` |
| Administrator (at `/administration/connexion`) | `administrateur@oliveconnect.tn` |

The passwords are defined in `ComptesDemonstration.MOT_DE_PASSE` and in `application-dev.yml` (administrator). They are
for local development only and are never used on the server.

### Tests

```powershell
cd backend;  .\mvnw test
cd frontend; npm test
```

---

## Documentation

- [Specification](docs/01-specification.md) · [Architecture](docs/02-architecture.md) · [Design decisions](docs/05-decisions.md)
- [Deployment plan](docs/07-plan-deploiement.md) · [Startup and demo guide](docs/08-guide-demarrage-et-demonstration.md)
- UML diagrams in [`docs/diagrams`](docs/diagrams), wireframes in [`docs/wireframes`](docs/wireframes)

The detailed documentation is written in French.
