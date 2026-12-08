<!-- forgex:begin:org.forgex.auth.spring-security -->
## Authentication (Spring Security)

This project uses Spring Security 6 with an HTTP-session login lifecycle.

| Endpoint | Behaviour |
|---|---|
| `POST /api/auth/login` | Verifies a BCrypt password, stores an authenticated session (the session cookie is the token) |
| `POST /api/auth/logout` | Invalidates the session and clears the security context |
| `POST /api/auth/register` | Creates an account honouring the password policy |
| `GET /api/auth/me` | Validates the current session and returns the account name |

Every other `/api/**` route requires an authenticated session; unauthenticated requests receive a
JSON 401 from the security entry point.

### Security notes

- Passwords are hashed with BCrypt; plaintext passwords are never stored or logged.
- Failed logins trigger a temporary lockout after the configured attempt count.
- Sessions are cookie-backed (`FORGEX_SESSION`, `HttpOnly`, `SameSite=Lax`) with the configured
  timeout; CSRF protection is disabled for this JSON API and can be re-enabled for browser
  form-based clients.
- On first startup, an `admin` account is created. Set `FORGEX_ADMIN_PASSWORD` (12+ characters) to
  choose the password; otherwise a random one is printed once in the startup log and should be
  changed immediately.
- Login credentials are stored in `auth_account`. Replace `SpringSecurityAccountRepository` with
  your own user store if the project already manages users.
<!-- forgex:end:org.forgex.auth.spring-security -->
