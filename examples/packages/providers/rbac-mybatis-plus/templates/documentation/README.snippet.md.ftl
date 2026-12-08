<!-- forgex:begin:org.forgex.authorization.rbac -->
## Authorization (RBAC)

Roles and permissions are managed by the RBAC provider and enforced through Sa-Token:

- `RbacStpInterface` resolves an account's roles and permissions for `@SaCheckRole` /
  `@SaCheckPermission` annotations.
- The administration API is under `/api/admin/rbac/**` and requires the `rbac:admin` permission
  (configurable). The bootstrapped `admin` account has the `ADMIN` role with this permission.
- Permission/role lookups are cached for a short, configurable period and invalidated on writes.

### Seeded data

| Role | Permission |
|---|---|
| `ADMIN` | `rbac:admin`, plus `user:read`, `user:update` |
| `USER` | `user:read` |

### Assigning roles

```text
POST /api/admin/rbac/assignments
{ "account": "alice", "roleCode": "USER" }
```

Do not treat authentication as authorization: a logged-in user has no elevated permission until a
role is assigned. Row-level data scope is a separate provider.
<!-- forgex:end:org.forgex.authorization.rbac -->