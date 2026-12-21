# Developer Guide

## Prerequisites

- Java 21
- Docker Desktop or another Docker-compatible engine
- A Google OAuth 2.0 Web application client
- Git
- Node.js 22 LTS and npm

Use the committed Maven wrapper instead of relying on a machine-specific Maven version.

## Local backend setup

1. Copy `.env.example` to an ignored local environment file or configure the variables
   through the IDE. Never commit populated secrets. The example targets the shared local
   PostgreSQL container on port `5432`.

2. Ensure the shared PostgreSQL container and Auth Server database are available:

   ```powershell
   npm ci
   npm run db:ensure
   ```

3. Enter the backend module and generate a development signing JWK Set:

   ```powershell
   cd backend
   .\mvnw.cmd -q exec:java -Dexec.mainClass=io.github.avin15cs.authserver.tools.JwkGenerator
   ```

4. Register this Google callback for local development:

   ```text
   http://localhost:9000/login/oauth2/code/google
   ```

5. Start the service with the local profile:

   ```powershell
   .\mvnw.cmd spring-boot:run -Dspring-boot.run.profiles=local
   ```

The local issuer is `http://localhost:9000`. Discovery is available at
`http://localhost:9000/.well-known/openid-configuration`.

For a development-only local administrator, set these values in the ignored `.env` file:

```dotenv
LOCAL_LOGIN_ENABLED=true
LOCAL_ADMIN_USERNAME=admin
LOCAL_ADMIN_PASSWORD=choose-a-local-password
```

The local profile seeds or refreshes that account's BCrypt hash and persisted `AUTH_ADMIN`
role at startup. Local form login is rejected when either the flag is false or the active
profile is not `local`. Never carry these development credentials into production.

To exercise the production invitation path locally, also set `PASSWORD_LOGIN_ENABLED=true`.
Sign in as an existing `AUTH_ADMIN`, open **Users & roles**, create an invitation, copy its
one-time setup URL, and open it in a signed-out browser. The recipient selects a 3-64 character
username and a password of at least 12 characters. `AUTH_INVITATION_TTL` defaults to `24h` and
may not exceed seven days.

## Unified local development

After `.env` contains the required local configuration, install the locked administration UI
dependencies and start both applications:

```powershell
npm --prefix admin-ui ci
npm run dev
```

The root command loads `.env`, idempotently starts `postgres-db`, provisions only the
`authserver` database and role, starts the backend with the committed Maven wrapper and `local`
Spring profile, and starts Vite on port 5173. Backend and frontend logs are labeled separately;
press `Ctrl+C` once to stop both application processes.

URL Shortener has the same PostgreSQL service definition and bootstrap behavior. Whichever
repository starts first creates `postgres-db`; the other reuses that container and provisions
its own logical database. Local state is retained in the shared
`url-shortener_postgres_data` volume. Do not use `docker compose down --volumes`: it would
delete both services' local databases. Stop the shared database explicitly only when neither
application needs it:

```powershell
docker stop postgres-db
```

After signing in as a persisted `AUTH_ADMIN`, open Swagger UI at
`http://localhost:9000/swagger-ui.html`. Its OpenAPI JSON is served from `/v3/api-docs` and
documents only `/api/**` management and session endpoints. For a mutation, first call
`GET /api/session` and send the returned CSRF token using its returned header name.

## Full application with Docker Compose

Configure `.env` with the local database credentials, private JWK Set, Google OAuth client,
and URL Shortener client secret as in the native setup. Stop any native Auth Server process
on port 9000 and run from the repository root:

```powershell
npm run compose:up
```

The command ensures the shared PostgreSQL container and service-owned database exist, then
builds and starts the combined Spring Boot and React application container. Compose overrides
the JDBC host to `postgres`, sets the local Spring profile, and sets the public issuer and
admin UI origin to `http://localhost:9000`. Secrets are read from `.env` at runtime. Both the
admin UI and discovery endpoint are available on port 9000 without a separate Vite process.
The Google callback remains `http://localhost:9000/login/oauth2/code/google`.

Use the URL Shortener frontend's actual origin for `URL_SHORTENER_POST_LOGOUT_URI` in `.env`
(for its Docker Compose frontend, `http://localhost/`).

For detached operation and readiness checks:

```powershell
npm run compose:up -- --detach
docker compose ps auth-server
docker compose logs -f auth-server
```

Stop the application with `docker compose stop auth-server`, or press `Ctrl+C` when running
the attached startup command. The shared database stays running for both repositories.
The shared Compose project may report URL Shortener containers as orphans. Keep those
containers by avoiding `--remove-orphans` and use the service-specific stop command.

## Environment variables

| Variable | Purpose | Secret |
| --- | --- | --- |
| `DATABASE_URL` | PostgreSQL JDBC URL | No |
| `DATABASE_USERNAME` | PostgreSQL user | No |
| `DATABASE_PASSWORD` | PostgreSQL password | Yes |
| `DATABASE_POOL_SIZE` | Maximum JDBC pool size | No |
| `AUTH_ISSUER` | Externally visible, exact issuer URL | No |
| `AUTH_UI_ORIGIN` | Post-login browser destination for the administration UI | No |
| `LOCAL_LOGIN_ENABLED` | Enables development-only local credential login under the `local` profile | No |
| `LOCAL_ADMIN_USERNAME` | Development-only local administrator username | No |
| `LOCAL_ADMIN_PASSWORD` | Development-only local administrator password, stored as a hash | Yes |
| `PASSWORD_LOGIN_ENABLED` | Enables invited username/password accounts in any profile | No |
| `AUTH_INVITATION_TTL` | Lifetime of one-time account setup links, maximum seven days | No |
| `AUTH_JWK_SET` | Private signing JWK Set | Yes |
| `ACCESS_TOKEN_TTL` | Access-token lifetime | No |
| `REFRESH_TOKEN_TTL` | Refresh-token lifetime | No |
| `GOOGLE_CLIENT_ID` | Google Web client identifier | No |
| `GOOGLE_CLIENT_SECRET` | Google Web client secret | Yes |
| `AUTH_ADMIN_EMAILS` | Verified break-glass bootstrap emails | Sensitive config |
| `URL_SHORTENER_CLIENT_ID` | Interactive URL Shortener client ID | No |
| `URL_SHORTENER_CLIENT_SECRET` | Interactive confidential-client secret | Yes |
| `URL_SHORTENER_REDIRECT_URI` | Exact Authorization Code callback | No |
| `URL_SHORTENER_POST_LOGOUT_URI` | Exact post-logout redirect | No |
| `URL_SHORTENER_AUDIENCE` | URL API access-token audience | No |
| `URL_SHORTENER_AUTOMATION_ENABLED` | Enables the service client | No |
| `URL_SHORTENER_AUTOMATION_CLIENT_ID` | Machine-client ID | No |
| `URL_SHORTENER_AUTOMATION_CLIENT_SECRET` | Machine-client secret | Yes |
| `COOKIE_SECURE` | Requires HTTPS for the session cookie | No |

Production must set `COOKIE_SECURE=true` and terminate TLS before requests reach the
application. `AUTH_ISSUER` must exactly match the public HTTPS issuer.

## Tests

Run the complete verification suite:

```powershell
cd backend
.\mvnw.cmd verify
```

Integration tests use PostgreSQL Testcontainers and therefore require Docker. Tests must
cover migrations, persistent client behavior, token claims, authorization boundaries,
and management mutations rather than mocking away protocol behavior.

## Management API development

The browser first calls `GET /api/session` after Google or local login. Its response contains the safe
current-user view, the current persisted `admin` decision, and `csrf.headerName` plus
`csrf.token`. Send that header on every `POST`, `PUT`, or other mutating management request.
Do not disable CSRF for local frontend development.

Before authentication, `GET /api/login-options` returns whether password login is available and
the CSRF form parameter required by `POST /login`. It does not disclose configured usernames.

Invitation endpoints are:

- `GET /api/admin/invitations`
- `POST /api/admin/invitations` (returns `setupUrl` once)
- `DELETE /api/admin/invitations/{invitationId}`
- `GET /api/invitations/setup` with the token in `X-Invitation-Token`
- `POST /api/invitations/accept` with the token in `X-Invitation-Token`

The setup link places its token in the URL fragment so it is not sent in HTTP requests; the UI
removes it from the address bar before using the token header. The two token endpoints are public
but remain CSRF-protected for acceptance. The database stores
only a SHA-256 token hash, and an accepted, expired, revoked, or superseded token cannot be reused.

Client endpoints are:

- `GET /api/admin/clients?search=&limit=50&offset=0`
- `GET /api/admin/clients/{id}`
- `POST /api/admin/clients`
- `PUT /api/admin/clients/{id}`
- `PUT /api/admin/clients/{id}/enabled`

Creation accepts an `INTERACTIVE` or `SERVICE` client with explicit grants, scopes, audience,
redirect URIs, and public/confidential status. A confidential creation response contains
`clientSecret` once. Subsequent list, detail, and update responses contain neither plaintext nor
hashed secrets. Local HTTP redirects are accepted only for loopback hosts; an HTTPS issuer makes
HTTPS redirects mandatory.

User listing supports `search`, `limit`, and `offset` query parameters. Role replacement remains
`PUT /api/admin/users/{userId}/roles/{audience}`.

## Database changes

- Add a new formatted-SQL changeset under
  `backend/src/main/resources/db/changelog/changes/` and include it from
  `db.changelog-master.yaml`.
- Never edit an applied changeset.
- Keep schema changes backward-compatible with rolling deployment when possible.
- Test migrations against PostgreSQL, not only an in-memory database.
- Liquibase is intentionally required because authorization state and audit data must evolve
  deterministically across environments.

Spring Boot's Liquibase starter provides the migration integration and engine. The service uses
Liquibase formatted SQL so PostgreSQL-specific DDL remains explicit while the migration tool is
consistent with the URL Shortener service. Each service has its own database and Liquibase
history inside the shared local server. Add forward changesets instead of changing history.

## Admin UI development

To run only the frontend, install the exact locked dependencies and start Vite from `admin-ui/`:

```powershell
cd admin-ui
npm ci
npm run dev
```

Vite proxies API, OAuth, login, logout, actuator, and discovery paths to port 9000. Keep
the Spring Boot service running there while developing the UI. The browser continues to
use the server-side `AUTH_SESSION` cookie and never stores OAuth tokens in JavaScript.

Run all frontend checks before opening a PR:

```powershell
npm run lint
npm test -- --run
npm run build
```

The production Dockerfile builds the locked frontend with Node 22, copies its static output
into the Spring Boot application, and serves both from the auth-server origin.

The backend contracts required by `ADMIN_UI_REQUIREMENTS.md` are available. Do not use mock
production data in place of them.

## Branch workflow

1. Update local `dev`.
2. Create a focused feature branch.
3. Implement code, tests, migrations, and documentation together.
4. Open a PR targeting `dev` and wait for required checks.
5. Promote `dev` to `main` only through a production promotion PR.
