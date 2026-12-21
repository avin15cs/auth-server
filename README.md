# Auth Server

Standalone OAuth 2.0 Authorization Server and OpenID Connect Provider for
`avin15cs` applications. People authenticate with Google or an administrator-invited
username/password account; applications trust tokens issued by this service.

## Security model

- Google login plus explicitly enabled, administrator-invited password accounts.
- Authorization Code flow with mandatory PKCE.
- Short-lived JWT access tokens and rotated refresh tokens.
- Scoped Client Credentials tokens for confidential machine clients.
- PostgreSQL persistence for clients, grants, consents, and internal users.
- External private JWK configuration with overlapping-key rotation support.
- Exact redirect URI allowlists and one client registration per application.
- Audience-scoped application roles and an audited administrator boundary.

Set `AUTH_ADMIN_EMAILS` to a comma-separated list of verified Google emails that may
bootstrap the first auth-server administrators. Remove entries after durable
administrators have been assigned unless they are intentionally retained for
break-glass access.

## Local development

Requirements: Java 21, Node.js 22, Docker, a Google Web OAuth client, and a private JWK Set. Use the
committed Maven wrapper; a system Maven installation is optional.

```bash
cp .env.example .env
# Generate a private JWK Set, then store the output in your local secret configuration:
cd backend
./mvnw -q exec:java -Dexec.mainClass=io.github.avin15cs.authserver.tools.JwkGenerator
# Return to the repository root and fill the remaining secrets.
cd ..
npm ci
npm --prefix admin-ui ci
npm run dev
```

The issuer is `http://localhost:9000`. Discovery is available at
`/.well-known/openid-configuration`.

`npm run dev` first ensures the shared local `postgres-db` container and the isolated
`authserver` database exist, then starts the backend and administration UI. URL Shortener uses
the same local PostgreSQL container but owns a separate `urlshortener` database.

For later starts from the repository root:

```bash
npm run dev
```

This uses the Maven wrapper with the local Spring profile and starts Vite on port 5173. Press
`Ctrl+C` once to stop both application processes; PostgreSQL remains available for either
service.

### Run the entire application in Docker

With Docker running and the local `.env` configured, stop any native Auth Server process
using port 9000, then run from the repository root:

```bash
npm run compose:up
```

Compose builds the combined Spring Boot and React image and serves the administration UI
and OAuth/OIDC endpoints at `http://localhost:9000`. The command provisions the shared
PostgreSQL database first and attaches only to the application container. Press `Ctrl+C`
to stop Auth Server while keeping PostgreSQL available to URL Shortener.
Use `npm run compose:up -- --detach` to run in the background and
`docker compose stop auth-server` to stop it. See the developer guide for configuration.

Persisted `AUTH_ADMIN` users can open the management API documentation at
`/swagger-ui.html`. The OpenAPI JSON is available at `/v3/api-docs`; both endpoints require
the same authenticated administrator session as the management API.

The local profile can additionally bootstrap a development-only username/password
administrator when `LOCAL_LOGIN_ENABLED=true`. Local credentials are BCrypt-hashed in
PostgreSQL and rejected unless the `local` profile is active; Google login remains available.

Production password login is a separate capability. Set `PASSWORD_LOGIN_ENABLED=true`, sign in
with an existing Google-bootstrap `AUTH_ADMIN`, and create a one-time setup link on the Users
screen. The recipient chooses their username and password; only hashes of the invitation token
and password are stored. Never configure `LOCAL_ADMIN_PASSWORD` in production.

To run only the administration UI, use `npm ci` and `npm run dev` from `admin-ui/`; Vite proxies
same-origin service paths to port 9000. The production Docker image builds and serves the UI
with the backend.

The repository is organized as a monorepo: `backend/` contains the independently buildable
Spring Boot authorization server, while `admin-ui/` contains the independently buildable React
frontend. Root-level files coordinate local infrastructure, CI, documentation, and the combined
production image.

Project documentation:

- [Architecture](docs/ARCHITECTURE.md)
- [Developer guide](docs/DEVELOPER_GUIDE.md)
- [Admin UI requirements](docs/ADMIN_UI_REQUIREMENTS.md)
- [CI/CD pipeline](docs/CI_CD_PIPELINE.md)
- [Operations](docs/OPERATIONS.md)
- [Prioritized roadmap](docs/ROADMAP.md)
- [Engineering log](docs/PROJECT_LOG.md)

## Client integration

The URL Shortener backend should be an OAuth 2.0 confidential client/BFF. It owns the
client secret and session cookie; the React browser must not store access or refresh
tokens. Its API validates the authenticated session and associates every managed URL
with the internal `uid` claim.

### Machine-to-machine access

Enable the independent automation client and set a strong secret. Then request a token:

```bash
curl --user "$URL_SHORTENER_AUTOMATION_CLIENT_ID:$URL_SHORTENER_AUTOMATION_CLIENT_SECRET" \
  --data "grant_type=client_credentials" \
  --data "scope=urls.read" \
  http://localhost:9000/oauth2/token
```

The URL Shortener API must validate the issuer, signature, expiry, audience
`url-shortener-api`, and required `urls.*` scope. Machine tokens contain
`subject_type=client` and do not contain a user `uid`.

## Status

This repository establishes the hardened service foundation. Before an internet-facing
launch, complete the deployment-specific secret manager, TLS ingress, distributed
session strategy, rate limiting, audit export, backup/restore drill, and end-to-end
Google sandbox tests described in the operations runbook.
