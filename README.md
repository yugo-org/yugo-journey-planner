# yugo-journey-planner

Journey planner and place search for Yugo.

![Java 21](https://img.shields.io/badge/Java-21-orange)
![Spring Boot 4.0](https://img.shields.io/badge/Spring_Boot-4.0-6DB33F?logo=springboot&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-4169E1?logo=postgresql&logoColor=white)
![License: MIT](https://img.shields.io/badge/License-MIT-green)

`yugo-routing` answers "how do I get from here to there by bus". It builds an in-memory graph from the stops in [yugo-route](https://github.com/yugo-org/yugo-route), finds paths with A*, estimates arrival times with help from [yugo-ml](https://github.com/yugo-org/yugo-ml) and [yugo-tracking](https://github.com/yugo-org/yugo-tracking), and ranks the options.

[Yugo overview](https://github.com/yugo-org) · [Architecture](https://github.com/yugo-org#architecture) · [Run the platform](https://github.com/yugo-org/yugo-infra)

## Architecture

```mermaid
flowchart LR
    U[Client apps] --> G[yugo-routing]
    G -->|stops, geometry, fares| R[yugo-route]
    G -->|ETA, ranking| M[yugo-ml]
    G -->|live segment stats| K[yugo-tracking]
    G -->|rider type| A[yugo-auth]
    G --> P[Baato / Nominatim / OSRM]
    G --> DB[(PostgreSQL)]
```

## Features

- Journeys between stop IDs or coordinates, split into ride, transfer and walk legs
- Ranking by `FASTEST`, `CHEAPEST`, `FEWEST_TRANSFERS` or `BALANCED`
- Tiered ETA: ML model, live GPS, historical average, static baseline, distance default
- Place search, reverse geocoding and walking paths: Baato when a key is set, with OpenStreetMap services as fallback

## Tech stack

Java 21, Spring Boot 4.0, Spring Cloud (Eureka, OpenFeign), JGraphT, Caffeine, Spring Data JPA, Flyway, PostgreSQL, springdoc-openapi.

## Getting started

### Prerequisites

- JDK 21
- PostgreSQL
- `yugo-route` (needed to build the graph) and `yugo-eureka`; `yugo-ml`, `yugo-tracking` and `yugo-auth` for full results

### Configuration

| Variable | Default | Purpose |
|---|---|---|
| `DB_URL` | `jdbc:postgresql://.../yugodb?currentSchema=yugo_routing,public` (see config) | JDBC URL |
| `DB_USERNAME` | required | Database user |
| `DB_PASSWORD` | required | Database password |
| `YUGO_ML_URL` | `http://yugo-ml:8088` | ML service |
| `BAATO_API_KEY` | empty | Baato place search; optional |
| `EUREKA_HOST` | `yugo-eureka` | Eureka host |
| `EUREKA_USER / EUREKA_PASSWORD` | set your own | Eureka credentials |

### Run

```bash
git clone https://github.com/yugo-org/yugo-journey-planner
cd yugo-journey-planner
./mvnw spring-boot:run
```

The service listens on port `8085`; Swagger UI is at `/docs`.

The Dockerfile expects the parent directory as build context, with `yugo-commons` and `yugo-routing` side by side:

```bash
docker build -f yugo-routing/Dockerfile -t yugo-routing .
```

## API

| Method | Path | Purpose |
|---|---|---|
| POST | `/api/v1/routing/journeys` | Plan journeys |
| POST | `/api/v1/routing/admin/graph/rebuild` | Rebuild the graph |
| GET | `/api/v1/routing/health` | Graph status |
| GET | `/api/v1/places/search`, `/resolve`, `/reverse`, `/walk` | Places and walking paths (under `/api/v1/places`) |

The service does not authenticate requests itself; it is meant to sit behind the gateway.

```bash
curl -X POST http://localhost:8085/api/v1/routing/journeys \
  -H 'Content-Type: application/json' \
  -d '{"originStopId":"<stop-uuid>","destinationStopId":"<stop-uuid>","preference":"FASTEST"}'
```

## Project layout

```
src/main/java/com/yugo/routing/
  controller/  service/  client/   # API, graph/ETA/ranking, Feign clients
  model/  repository/  dto/  config/
src/main/resources/
  application.yml
  db/migration/
```

## Part of Yugo

Yugo is a smart public transit platform for Kathmandu: NFC/QR fare payment and live bus tracking. See all repositories at [github.com/yugo-org](https://github.com/yugo-org).

## License

[MIT](LICENSE)
