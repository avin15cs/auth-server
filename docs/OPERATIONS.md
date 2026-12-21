# Operations

## Required secrets

- `GOOGLE_CLIENT_SECRET`
- `URL_SHORTENER_CLIENT_SECRET`
- `DATABASE_PASSWORD`
- `AUTH_JWK_SET` containing the private signing key
- `URL_SHORTENER_AUTOMATION_CLIENT_SECRET` when
  `URL_SHORTENER_AUTOMATION_ENABLED=true`

Supply secrets through the deployment platform's secret manager. Do not put them in
environment files in source control, container images, logs, or CI variables visible to
forked pull requests.

The configured local bootstrap account is a development aid only. Production must leave
`LOCAL_LOGIN_ENABLED=false` and must not provide `LOCAL_ADMIN_PASSWORD`. Production password
accounts instead require `PASSWORD_LOGIN_ENABLED=true` and must be created through audited
administrator invitations.

## Password-account bootstrap and invitations

Use a verified Google account in `AUTH_ADMIN_EMAILS` to establish the first production
administrator. That administrator creates an invitation on the Users screen and transfers the
one-time HTTPS setup link to the intended recipient through an approved channel. The recipient
chooses their own username and password; administrators never handle the plaintext password.

Invitation tokens use 256 bits of randomness, are stored only as SHA-256 hashes, default to a
24-hour lifetime, and become unusable after acceptance, revocation, expiry, or reissue for the
same email. Passwords require at least 12 characters and are stored with the application's
delegating BCrypt encoder. Keep `AUTH_INVITATION_TTL` at or below seven days. Audit events cover
creation, acceptance, revocation, and invited administrator grants.

Before exposing password login publicly, enforce login and invitation endpoint rate limits at
the ingress. Password reset and administrator credential disablement are not part of this
invitation milestone; retain a tested Google break-glass administrator until those operations
are delivered.

## Google configuration

Create a Web application OAuth client and register this exact callback:

```text
https://<auth-host>/login/oauth2/code/google
```

For local development, also register:

```text
http://localhost:9000/login/oauth2/code/google
```

Only `openid`, `profile`, and `email` are requested.

## Bootstrap administrator

Set `AUTH_ADMIN_EMAILS` to one or more comma-separated, verified Google email addresses.
At the next successful login, each matching account receives `AUTH_ADMIN` for the
`auth-server` audience and the grant is written to `admin_audit_event`. The comparison is
case-insensitive. Treat this setting as break-glass configuration: keep it in deployment
configuration rather than source control and remove entries that should no longer regain
administrator access on login.

The management endpoints under `/api/admin/**` require the session authority
`ROLE_AUTH_ADMIN`. Role changes replace the target user's role set for one audience and
are audited. An administrator cannot remove their own `AUTH_ADMIN` role through the API.

## Health and rollout

- Liveness: `/actuator/health/liveness`
- Readiness: `/actuator/health/readiness`
- Run Liquibase before accepting traffic. The application executes its changelog during startup
  and must not receive traffic until startup and readiness checks succeed.
- Browser sessions are stored in PostgreSQL, so multiple instances can run behind TLS
  without sticky sessions. Use rolling deployments and keep session schema compatible.

## Administration UI

The production image serves the compiled administration SPA from the auth-server origin.
Do not deploy it on a separate origin without a new cookie, CSRF, and content-security-policy
review. The UI contains no runtime secrets and uses only the `AUTH_SESSION` cookie plus the
CSRF value returned by `/api/session`. Generated client secrets exist in browser memory only
for the creation confirmation and must be transferred immediately to the target workload's
secret manager.

Deploy backend and UI changes as one immutable image. A rollback therefore restores both the
management API and its matching frontend contract; database compatibility requirements still
apply.

The generated Swagger UI and OpenAPI description are available only to persisted
`AUTH_ADMIN` sessions. Treat them as administrative surfaces, keep them behind the same TLS and
access controls as the administration UI, and do not weaken their authorization for production.
Swagger mutations remain CSRF-protected and require the token contract from `/api/session`.

## Machine clients

Give each workload its own client ID and secret, the minimum required scopes, and an
explicit resource-server audience. Do not reuse the interactive URL Shortener client
secret or enable OpenID scopes for Client Credentials clients.

Create new clients through the authenticated management API. Confidential-client plaintext
secrets are available only in the creation response; transfer them directly to the workload's
secret manager and explicitly complete the UI acknowledgement. The database stores only the
password hash, so a lost secret cannot be recovered and requires the planned credential-rotation
capability. Disabling a client removes it from protocol lookup immediately, preventing new
authorization and token requests; already-issued self-contained access tokens remain valid until
expiry and resource servers must continue enforcing their short lifetime.

The configured URL Shortener clients remain bootstrap registrations. Their deployment secrets
still come from runtime secret configuration, while their audience and enabled state are
reconciled into `auth_client_metadata` at startup. Prefer the management API for new clients.

## OAuth callback troubleshooting

After deploying the authorization-code token issuance repair, use a fresh authorization
request and sign in again. A browser session created before the fix may lack Google
authentication-factor metadata. Existing authorization records and user accounts do not
need a database reset. Restarting development services alone does not clear persisted
browser sessions, so use a new private browser session or sign out of the Auth Server.

## Signing-key rotation

1. Add the new private JWK and retain the old public JWK in `AUTH_JWK_SET`.
2. Deploy with the new key selected for signing.
3. Wait longer than the maximum token lifetime plus clock skew.
4. Remove the old key and deploy again.
