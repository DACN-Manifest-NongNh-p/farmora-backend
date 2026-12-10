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

### Apply the registration account-type field

Keycloak stores User Profile configuration separately from the realm import JSON. Apply `account_type` once after the realm exists:

```powershell
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh config credentials --server http://localhost:8080 --realm master --user admin --password admin
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh update users/profile -r agri-platform -f /opt/keycloak/user-profile.json
```

If `KEYCLOAK_ADMIN` or `KEYCLOAK_ADMIN_PASSWORD` differs in `.env`, substitute those values in the credentials command. The profile JSON is mounted separately at `/opt/keycloak/user-profile.json`; it is intentionally outside the realm-import folder.

### Create the user-sync client (realms imported before it existed)

The admin's Users page reads every account through the Keycloak Admin API as the `farmora-api` service account, which has only `realm-management` → `view-users`.

- **New Keycloak database:** the client comes with the realm import.
- **Realm imported earlier:** create the client once:

```powershell
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh config credentials --server http://localhost:8080 --realm master --user admin --password admin
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh create clients -r agri-platform -s clientId=farmora-api -s "name=Farmora API" -s enabled=true -s publicClient=false -s serviceAccountsEnabled=true -s standardFlowEnabled=false -s directAccessGrantsEnabled=false -s secret=farmora-api-local-secret
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh add-roles -r agri-platform --uusername service-account-farmora-api --cclientid realm-management --rolename view-users
```

The API uses `KEYCLOAK_SYNC_CLIENT_ID` / `KEYCLOAK_SYNC_CLIENT_SECRET`, defaulting to `farmora-api` / `farmora-api-local-secret`. Outside local development, give the client a new secret and set it in `.env`.

The login theme and realm/client are imported from files. Because the Keycloak database persists, editing the realm import JSON does not overwrite an existing realm. Use the Admin Console or `kcadm.sh` for live realm changes. The theme directory is mounted with caching disabled for local development, so CSS/JS edits can be checked by refreshing the browser.

### Upgrading a realm created before the BRD alignment

Older realms have the `PRODUCER` and `LOGISTICS` roles instead of `SUPPLIER`. On an existing Keycloak database, rebuild the role-assigner extension (`docker compose build keycloak`), then run:

```powershell
docker compose up -d keycloak
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh config credentials --server http://localhost:8080 --realm master --user admin --password admin
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh create roles -r agri-platform -s name=SUPPLIER -s "description=Farm household, cooperative or business that supplies produce"
docker compose exec keycloak /opt/keycloak/bin/kcadm.sh update users/profile -r agri-platform -f /opt/keycloak/user-profile.json
```

Then, for each former producer account, add `SUPPLIER` (`kcadm.sh add-roles -r agri-platform --uusername <user> --rolename SUPPLIER`) and set its `account_type` attribute to `SUPPLIER`. Former logistics accounts have no area any more and can be disabled. The API's Flyway migration `V4` converts the copies stored in `app_user` and the announcement audiences on its next start. The simplest alternative for a local machine is `docker compose down -v` followed by a fresh import (this deletes local users).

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

`docker compose down -v` deletes the Keycloak PostgreSQL volume, including local users and realm state. Use it only when intentionally resetting local identity data; after re-importing the realm, apply `user-profile.json` again.

## Troubleshooting

- **Spring Whitelabel page at `localhost:8081`:** the request reached Spring instead of Keycloak. Confirm Compose maps `8081:8080` and do not set Spring to host port `8081`.
- **Backend fails with “Port already in use”:** check host port `8082`. The API is configured for `8082`; stop the process using that port or update both the backend and `VITE_API_URL`.
- **Keycloak login says invalid redirect URI:** use the Vite origin `http://localhost:5173`; update the `farmora-web` client if intentionally using another port.
- **Signup has no account-type choices:** apply the User Profile JSON using the kcadm commands above. Importing an existing realm does not automatically reapply it.
- **Forgot Password does not send an email:** configure SMTP under the realm's email settings; no local mail server is included.
- **API returns 401:** ensure the backend is running, initialize/login through the SPA, and call protected APIs through `apiFetch()` so it attaches a current Bearer token.