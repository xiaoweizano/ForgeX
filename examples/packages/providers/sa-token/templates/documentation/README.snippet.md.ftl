<!-- forgex:begin:org.forgex.auth.sa-token -->
## Authentication (Sa-Token)

This project uses [Sa-Token](https://sa-token.cc/) for token validation and session management.
Every route under `/api/**` requires a valid token.

### Configuration

| Key | Meaning |
|---|---|
| `sa-token.token-name` | Token header/cookie name |
| `sa-token.timeout` | Token lifetime in seconds |
| `sa-token.is-concurrent` | Allow multiple valid tokens per user |
| `sa-token.is-share` | Allow clients to share a token |

### Application responsibilities

This provider validates existing tokens. It does not create a login endpoint or store user
credentials. The application must issue tokens through `StpUtil.login(...)` after verifying
credentials with an appropriate password hash, and must call `StpUtil.logout()` for logout.

Do not commit real secrets. Supply runtime secrets through environment variables or an external
configuration source.
<!-- forgex:end:org.forgex.auth.sa-token -->