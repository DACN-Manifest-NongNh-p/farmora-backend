# Farmora Backend: API + Identity

Backend of Farmora, a B2B platform that connects agricultural supply with business demand. This repository holds everything that runs on the server side of the browser app:

| Part | Stack | Folder |
| --- | --- | --- |
| REST API | Spring Boot 3.5 (Java 21), OAuth2 resource server, Spring Data JPA, Flyway | `src/`, `pom.xml` |
| Identity | Keycloak 26: realm `agri-platform`, Farmora login theme, role-assigner extension | `keycloak/` |
| App database | PostgreSQL 16: local `app-db` container, or a shared Neon project | `src/main/resources/db/migration/` (schema), `compose.yml` (container) |

The other parts of Farmora are separate repositories:

| Repository | What | Talks to this repository through |
| --- | --- | --- |
| `farmora-frontend` | React SPA | Keycloak login (OIDC + PKCE) and `REST + Bearer JWT` to the API |
| `farmora-ai` | FastAPI assistant service (Elasticsearch + Gemini) | The API calls it (`AI_SERVICE_URL`); it reads `GET /api/public/site` |

## Architecture

```mermaid
flowchart LR
    FE[farmora-frontend<br/>React SPA :5173] -->|"login (OIDC + PKCE)"| KC[Keycloak :8081<br/>keycloak/]
    FE -->|"REST + Bearer JWT"| API[Spring Boot API :8082<br/>src/]
    API -->|"validates JWT"| KC
    API -->|"Admin API, read-only<br/>(farmora-api service account)"| KC
    API -->|"assistant chat"| AI[farmora-ai :8000]
    AI -->|"GET /api/public/site"| API
    KC --- KDB[(keycloak-db<br/>PostgreSQL)]
    API --- ADB[(app database<br/>app-db :5433 or Neon)]
```

Rules that hold across the system:

- The API trusts **only the token** for who the user is (`sub`, `preferred_username`, realm roles). It never trusts ids sent in a request body.
- `/api/public/**` is open.
- `/api/admin/**` needs `ROLE_ADMIN`, checked twice: in `SecurityConfig` and with `@PreAuthorize`.
- Every other `/api/**` needs a valid token.
- Errors come back as problem details with a readable `detail`.
- The browser never calls the AI service; `/api/assistant/**` proxies it with authentication and rate limiting.

## Roles

| Role | How you get it | Lands on (frontend) |
| --- | --- | --- |
| Supplier | Sign-up (account type) | `/supplier` |
| Buyer | Sign-up (account type) | `/buyer` |
| Coordinator | Granted by an admin in Keycloak | `/coordinator` |
| Admin | Granted by an admin in Keycloak | `/admin` |

The realm import creates demo accounts `farmora.supplier` / `Supplier@123`, `farmora.buyer` / `Buyer@123` and `farmora.coordinator` / `Coordinator@123`. The admin account is created with the commands in [docs/auth](docs/auth/README.md#pre-provisioned-admin-account). The Keycloak console (`http://localhost:8081`) uses `admin` / `admin` from `.env`. More test accounts: [keycloak/seed](keycloak/seed/README.md).

## Run it locally

You need Docker Desktop, JDK 21 and Maven 3.9+. The full guide, with Keycloak first-time steps, Neon and troubleshooting, is in [docs/setup](docs/setup/README.md).

```powershell
# 1. Config (one file for Docker Compose and the API)
Copy-Item .env.example .env

# 2. Keycloak + PostgreSQL
docker compose up -d --build
#    first time only: apply the account-type field (docs/setup, "Apply the registration account-type field")

# 3. API, from the root of this repository (it reads .env from the working directory)
mvn spring-boot:run
```

| URL | What |
| --- | --- |
| http://localhost:8082/api/health | API health |
| http://localhost:8081 | Keycloak (its root opens the *master* console; that is normal) |

Then start the frontend from `farmora-frontend`. The AI service from `farmora-ai` is optional: without it only the assistant chat fails.

Checks: `mvn -q test` (no database, Keycloak or AI service needed).

### Coming from the single repository

`agri-supply-demand-platform` used one `compose.yml` at its root. This repository's Compose project has a new name (`farmora-backend`), so it starts with **empty volumes**: Keycloak imports the realm again and Flyway recreates the app tables. Both stacks publish the same ports, so run `docker compose down` in the old repository first. To keep the old local data instead, add `name: agri-supply-demand-platform` at the top of `compose.yml`.

## Configuration

All settings come from environment variables, read from `.env` when present (real environment variables win). See [.env.example](.env.example).

| Variable | Used by | Points to | Local default |
| --- | --- | --- | --- |
| `APP_DB_URL`, `APP_DB_USER`, `APP_DB_PASSWORD` | API | App database | `jdbc:postgresql://localhost:5433/farmora`, `farmora`, `farmora-local` |
| `KEYCLOAK_ISSUER_URI` | API | Keycloak realm, as the browser sees it | `http://localhost:8081/realms/agri-platform` |
| `KEYCLOAK_SYNC_CLIENT_ID`, `KEYCLOAK_SYNC_CLIENT_SECRET` | API, realm import | `farmora-api` service account | `farmora-api`, `farmora-api-local-secret` |
| `APP_CORS_ALLOWED_ORIGIN` | API | Frontend origin (one origin) | `http://localhost:5173` |
| `FRONTEND_URL` | Keycloak realm import | Frontend origin (redirect URIs, web origins, logout) | `http://localhost:5173` |
| `AI_SERVICE_URL` | API | `farmora-ai` | `http://localhost:8000` |
| `SERVER_PORT` | API | Port to listen on | `8082` |

`FRONTEND_URL` and `KEYCLOAK_SYNC_CLIENT_SECRET` are written into the realm only when it is first imported into an empty Keycloak database. On an existing realm, change the `farmora-web` and `farmora-api` clients in the Keycloak console.

The frontend must be built with matching values: `VITE_API_URL` = this API's public URL, `VITE_KEYCLOAK_URL` = Keycloak's public URL.

## Docker images and deployment

| Image | Built from | Contents |
| --- | --- | --- |
| `farmora-api` | `Dockerfile` | The API jar on a Java 21 JRE; listens on 8082 |
| `farmora-keycloak` | `keycloak/Dockerfile` | Keycloak + role-assigner extension + login theme + realm import (with the registration profile) |

### Running the API in Docker

`docker compose --profile app up -d --build` also starts the `api` service. The token issuer must be the same URL for the browser and for the API container. Locally the browser uses `http://localhost:8081`, which the container cannot reach. So during development run the API on the host (`mvn spring-boot:run`). On a server, use a public Keycloak URL (for example `https://auth.example.com/realms/agri-platform`) for `KEYCLOAK_ISSUER_URI`; it works from both sides.

### Keycloak in production

`compose.yml` runs Keycloak with `start-dev` for local development. In a deployment:

- run `start --import-realm` instead of `start-dev`, with `KC_HOSTNAME=https://auth.example.com` and, behind a reverse proxy, `KC_PROXY_HEADERS=xforwarded` and `KC_HTTP_ENABLED=true`;
- leave theme caching on (drop the `--spi-theme--*` flags) and drop the bind mounts: the image already contains the theme and realm;
- change `KEYCLOAK_ADMIN_PASSWORD`, `KEYCLOAK_DB_PASSWORD` and `KEYCLOAK_SYNC_CLIENT_SECRET`, and set `FRONTEND_URL` to the frontend's public origin before the first start;
- the registration profile (phone, account type) comes with the realm import; `user-profile.json` is the same profile, for applying it to a realm created earlier;
- configure SMTP in the realm if password-reset emails are needed.

The login theme uses copies of the frontend's `logo.png` and `auth-pic.jpg` (`keycloak/themes/farmora/login/resources/img/`). When the logo changes in `farmora-frontend/src/assets/`, copy it here too.

### Known limit

The API accepts CORS from a single origin (`app.cors.allowed-origin`, `SecurityConfig`). Serving the frontend from several domains needs a code change there.

## Database

There are **two separate PostgreSQL databases**. They are never joined.

| Database | Owner | Holds | Where |
| --- | --- | --- | --- |
| `keycloak-db` | Keycloak | Accounts, password hashes, roles, sessions, realm settings | Docker only (not published to the host) |
| App database (`farmora` locally, `neondb` on Neon) | Farmora API | Everything Farmora itself stores | `app-db` container on port 5433, or Neon |

The API never reads Keycloak's tables. It gets users from tokens and from the Keycloak Admin API.

### Tables today

| Table | Purpose | Written by |
| --- | --- | --- |
| `app_user` | Everyone with a Farmora account, keyed by the **Keycloak id**. No passwords. | `GET /api/me` at each sign-in; `POST /api/admin/users/sync` |
| `product` | Crop catalog (M02 CROP_TYPE). Switched off, never deleted. | Admin → Products |
| `crop_category`, `measurement_unit`, `variety`, `quality_standard`, `product_standard`, `quality_grade`, `quality_attribute`, `delivery_zone`, `product_zone` | M02 shared catalogs, seeded by V1 | Migrations |
| `supplier`, `production_area`, `production_area_crop`, `verification_document`, `verification_record` (+ `_document`) | M03 supplier identity and production areas, their evidence files and the coordinator's decisions | `/api/supplier/**`, `/api/coordinator/verification/**` |
| `buyer`, `buyer_procurement_category`, `buyer_preferred_region`, `buyer_verification_document`, `buyer_verification_record` (+ `_document`) | M04 buyer profile, evidence files, business and representative checks | `/api/buyer/**`, `/api/coordinator/verification/**` |
| `coordinator`, `verification_event` | Coordinators who took a request; the history of every request (submitted, taken, edited, re-verification) | Verification services |
| `announcement` | Admin messages with audience and time window | Admin → Announcements |
| `platform_setting` | Operating rules that differ from the default | Admin → Operating rules |
| `site_content` | Landing-page text that differs from the default | Admin → Site content |

- `platform_setting` and `site_content` store **only overrides**. The defaults live in code (`PlatformRule.java` here, `siteContent.ts` in the frontend), so "restore default" deletes the row.
- `app_user` is the anchor for every future business table: anything owned by a person references `app_user.keycloak_id`.

Details, including the `updated_by` / `updated_at` columns: [docs/admin](docs/admin/README.md#database).

### Migrations

Flyway applies `src/main/resources/db/migration/` when the API starts. Hibernate only checks the schema (`ddl-auto: validate`).

| Version | File | Adds |
| --- | --- | --- |
| V1 | `V1__core.sql` | `app_user` (with `phone`), site configuration, `product` and the M02 catalogs (+ seed) |
| V2 | `V2__entity_verification.sql` | M03 supplier identity and production areas, M04 buyer profile, decision records and history (SRD-01) |

The migrations were rebuilt from scratch for SRD-01. A database migrated with the earlier V1–V4 files must be reset: locally `docker compose down -v` (this also resets Keycloak), on Neon a new branch or an emptied database.

Decision records and the history are append-only: database triggers refuse UPDATE and DELETE on them. Evidence files are kept on disk (`APP_STORAGE_DIR`, default `./data/uploads`), not in the database.

Change the schema only with a **new** `V3__….sql`. Never edit an applied file: Flyway checksums them and the API refuses to start. Never alter tables by hand on Neon either. To try a migration safely, create a Neon branch and point `.env` at it.

## Repository map

| Path | Contents |
| --- | --- |
| `src/main/java/com/agrisupply/platform/` | `config/` (security, role mapping), `controller/`, `service/`, `domain/` (entities), `repository/`, `dto/` |
| `src/main/resources/` | `application.yml`, Flyway migrations |
| `src/test/` | Controller security tests and service tests |
| `keycloak/` | `Dockerfile`, realm import (with the registration profile), `user-profile.json`, login theme, role-assigner extension, test accounts (`seed/`) |
| `db/seed/` | SQL seed for the local test accounts (run by hand, see `keycloak/seed`) |
| `compose.yml` | `keycloak-db`, `keycloak`, `app-db`, and `api` (profile `app`) |
| `docs/` | [setup](docs/setup/README.md), [auth](docs/auth/README.md), [admin](docs/admin/README.md) |

Role areas (supplier, buyer, coordinator) and the system demo script are documented in `farmora-frontend/docs`; the assistant's policies in `farmora-ai/docs/policy`.
