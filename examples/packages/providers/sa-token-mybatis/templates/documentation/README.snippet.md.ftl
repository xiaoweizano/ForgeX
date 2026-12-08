<!-- forgex:begin:org.forgex.auth.sa-token -->
## Authentication (Sa-Token)

This project uses [Sa-Token](https://sa-token.cc/) with a complete login/logout lifecycle.

| Endpoint | Behaviour |
|---|---|
| `POST /api/auth/login` | Verifies a BCrypt password, issues a Sa-Token session |
| `POST /api/auth/logout` | Revokes the current session token |
| `POST /api/auth/register` | Creates an account honouring the password policy |

Every other `/api/**` route requires a valid token (`Sa-Token` header or cookie).

### Security notes

- Passwords are hashed with BCrypt; plaintext passwords are never stored or logged.
- Failed logins trigger a temporary lockout after the configured attempt count.
- On first startup, an `admin` account is created. Set `FORGEX_ADMIN_PASSWORD` (12+ characters) to
  choose the password; otherwise a random one is printed once in the startup log and should be
  changed immediately.
- Login credentials are stored in `auth_account`. Replace `SaTokenAccountRepository` with your own
  user store if the project already manages users.
<!-- forgex:end:org.forgex.auth.sa-token -->