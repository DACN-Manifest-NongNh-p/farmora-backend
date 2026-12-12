# Local Setup and Run

Use this guide to run the Spring Boot API and the local Keycloak + PostgreSQL stack of this repository (`farmora-backend`) on Windows/PowerShell. The React app lives in the `farmora-frontend` repository and the AI assistant service in `farmora-ai`; each has its own setup guide.

## Requirements

- Docker Desktop using Linux containers, with Docker Compose available
- JDK 21
- Maven 3.9+

## 1. Configure local environment

From the root of this repository, copy the example file once:

```powershell
Copy-Item .env.example .env
```

The example uses local-only defaults. `.env` is read both by Docker Compose (Keycloak, PostgreSQL) and by the Spring Boot API (database, Keycloak issuer, CORS origin, AI service URL). The frontend has its own `.env.local` in `farmora-frontend`. Do not commit real secrets or expose the default admin credentials outside local development.

## 2. Start Keycloak and PostgreSQL

From the root of this repository:

```powershell
docker compose up -d --build
docker compose ps
```

`--build` builds the Keycloak image with the Farmora role-assigner extension (`keycloak/Dockerfile`). Rebuild after changing anything under `keycloak/extensions/`. The image also contains the login theme, the realm import and `user-profile.json`; Compose mounts the local folders over them so theme edits show without a rebuild.

Wait until `keycloak-db` and `app-db` are `healthy` and `keycloak` is `Up`. `app-db` is the API's own PostgreSQL database (site content, announcements, operating rules, product catalog), published on host port 5433; the API creates its tables with Flyway on first start. On first startup, Keycloak imports `keycloak/realms/agri-platform-realm.json`, replacing `${FRONTEND_URL}` and `${KEYCLOAK_SYNC_CLIENT_SECRET}` with the values from `.env`. Open the admin console at `http://localhost:8081/admin`; default local credentials are `admin` / `admin` unless overridden in `.env`.

### Registration profile: phone and account type

The realm import contains the registration profile: a required Vietnamese phone number and the required `account_type` choice (Buyer / Supplier). A new Keycloak database needs no extra step. The phone number reaches the API as the `phone` claim.

`keycloak/user-profile.json` is the same profile on its own. Apply it only to a realm imported before the profile was part of the import:

```powershell
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh config credentials --server http://localhost:8080 --realm master --user admin --password admin
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh update users/profile -r agri-platform -f /opt/keycloak/user-profile.json
```

If `KEYCLOAK_ADMIN` or `KEYCLOAK_ADMIN_PASSWORD` differs in `.env`, substitute those values in the credentials command. Such a realm also lacks the `phone-claim` mapper of the `farmora-web` client; the simplest fix locally is a reset (`docker compose down -v`).

### Create the user-sync client (realms imported before it existed)

The admin's Users page reads every account through the Keycloak Admin API as the `farmora-api` service account, which has only `realm-management` → `view-users`.

- **New Keycloak database:** the client and its `view-users` role come with the realm import.
- **Realm imported earlier:** create the client once:

```powershell
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh config credentials --server http://localhost:8080 --realm master --user admin --password admin
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh create clients -r agri-platform -s clientId=farmora-api -s "name=Farmora API" -s enabled=true -s publicClient=false -s serviceAccountsEnabled=true -s standardFlowEnabled=false -s directAccessGrantsEnabled=false -s secret=farmora-api-local-secret
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh add-roles -r agri-platform --uusername service-account-farmora-api --cclientid realm-management --rolename view-users
```

The API uses `KEYCLOAK_SYNC_CLIENT_ID` / `KEYCLOAK_SYNC_CLIENT_SECRET`, defaulting to `farmora-api` / `farmora-api-local-secret`. Outside local development, give the client a new secret and set it in `.env`.

The login theme and realm/client are imported from files. Because the Keycloak database persists, editing the realm import JSON does not overwrite an existing realm. Use the Admin Console or `kcadm.sh` for live realm changes. The theme directory is mounted with caching disabled for local development, so CSS/JS edits can be checked by refreshing the browser.

### Resetting after the SRD-01 rebuild

The Flyway migrations and the realm import were rebuilt from scratch for entity verification (SRD-01). A local setup created with the earlier files must start empty:

```powershell
docker compose down -v
docker compose up -d --build
```

This deletes the local Keycloak users and the app database. On Neon, point `APP_DB_URL` at a new branch or an emptied database: Flyway refuses to start on a database that holds the earlier migration history.

## 3. Start the Spring Boot API

Open a terminal at the root of this repository and run:

```powershell
mvn spring-boot:run
```

The API listens on `http://localhost:8082`.

The API connects to its database using `APP_DB_URL`, `APP_DB_USER` and `APP_DB_PASSWORD`, read from `.env` or from real environment variables (environment variables take precedence).

- **Local database (default):** leave the three variables unset. The API then uses `app-db` from step 2 at `jdbc:postgresql://localhost:5433/farmora`.
- **Shared Neon database:** uncomment the three `APP_DB_*` lines in `.env` and fill them in (the `APP_DB_USER` / `APP_DB_PASSWORD` lines above them are read by the API too, so set those to the Neon values as well). Get the host, user and password from Neon → Connect, with pooling turned off.
  - Use the JDBC form: `jdbc:postgresql://<host>/neondb?sslmode=require&channelBinding=require`, with the user and password on their own lines. Do not paste Neon's `postgresql://user:pass@…` string as the URL.
  - With Neon, `app-db` is not needed: run `docker compose up -d keycloak-db keycloak`.
  - Flyway creates the tables on the first start.
  - Share the password privately. `.env` is ignored by git.

Verify the API's public health endpoint from another terminal:

```powershell
Invoke-RestMethod http://localhost:8082/api/health
```

Expected response:

```json
{"status":"UP"}
```

Port `8080` is not the host API port: it is Keycloak's port inside the Docker network. The machine running this project already had another process on host `8080`, so the Spring API is configured for `8082`. Keep `VITE_API_URL` and `server.port` in sync if changing it.

## 4. Connect the frontend and the AI service

- **Frontend** (`farmora-frontend` repository): follow its README (`npm install`, `npm run dev`). Vite uses strict port `5173`; open `http://localhost:5173`. Keycloak's client only allows the origin in `FRONTEND_URL`, and the API only accepts CORS from `APP_CORS_ALLOWED_ORIGIN`. Both default to `http://localhost:5173`; change them together if the frontend runs elsewhere (`FRONTEND_URL` only applies to a fresh realm import; on an existing realm edit the `farmora-web` client).
- **AI service** (`farmora-ai` repository): optional. Without it everything works except the assistant chat. The API calls it at `AI_SERVICE_URL` (default `http://localhost:8000`).

A Farmora admin account is pre-provisioned for local development: username `farmora.admin`, temporary password `Admin@123` (you must change it on first login). See [Pre-provisioned admin account](../auth/README.md#pre-provisioned-admin-account), including the commands to create it on an existing database.

From the landing page, **Log in** and **Sign Up** go directly to Keycloak. Registration includes the required Buyer / Supplier choice. Forgot Password uses Keycloak's reset flow; actual email delivery needs SMTP configuration.

## Ports

| Host port | Service | Notes |
| --- | --- | --- |
| `5173` | React / Vite | Keycloak redirect URI and backend CORS origin |
| `8081` | Keycloak | Docker maps host `8081` to container `8080` |
| `8082` | Spring Boot API | `server.port` in `src/main/resources/application.yml` (or the `SERVER_PORT` environment variable) |
| `5432` | PostgreSQL (Keycloak) | Internal to Compose; not published to the host |
| `5433` | PostgreSQL (app, `app-db`) | The API's database; `docker compose down -v` also deletes it |
| `8080` | Keycloak container port | Use `http://keycloak:8080` from sibling containers or `http://localhost:8081` from the host |

## Verify and stop

Useful checks from the root of this repository:

```powershell
docker compose config --quiet
docker compose ps
mvn -q test
```

Stop services but keep the database volume with:

```powershell
docker compose down
```

`docker compose down -v` deletes the Keycloak and app database volumes, including local users and realm state. Use it only when intentionally resetting local data; the next start imports the realm (with its registration profile) again.

## Troubleshooting

- **Spring Whitelabel page at `localhost:8081`:** the request reached Spring instead of Keycloak. Confirm Compose maps `8081:8080` and do not set Spring to host port `8081`.
- **Backend fails with “Port already in use”:** check host port `8082`. The API is configured for `8082`; stop the process using that port or update both the backend and `VITE_API_URL`.
- **Keycloak login says invalid redirect URI:** use the Vite origin `http://localhost:5173`; update the `farmora-web` client if intentionally using another port.
- **Signup has no phone or account-type field:** the realm was imported before the profile was part of the import. Apply `user-profile.json` with the kcadm commands above, or reset locally.
- **Forgot Password does not send an email:** configure SMTP under the realm's email settings; no local mail server is included.
- **API returns 401:** ensure the backend is running, initialize/login through the SPA, and call protected APIs through `apiFetch()` so it attaches a current Bearer token.