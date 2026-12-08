<!-- forgex:begin:org.forgex.data-scope.mybatis-plus -->
## Data Scope (MyBatis-Plus)

Row-level filtering is applied by a MyBatis-Plus `DataPermissionInterceptor` that rewrites
SELECT/UPDATE/DELETE predicates with JSqlParser. Strategies:

| Strategy | Predicate |
|---|---|
| `ALL` | `1 = 1` |
| `CURRENT_DEPARTMENT` | `dept_id = :department` |
| `DEPARTMENT_AND_DESCENDANTS` | `dept_id IN (:department, :descendants…)` |
| `EXPLICIT_DEPARTMENTS` | `dept_id IN (:departments…)` |
| `OWN_RECORDS` | `create_by = :account` |

- When no scope is set for an authenticated request, the filter defaults to `OWN_RECORDS` so scoped
  queries **fail closed** instead of returning everything.
- Annotate administrative or cross-department endpoints with `@DataScopeIgnore` to bypass rewriting.
- `DataScopeContext` is request-scoped (thread-local) and cleared after each request.
- Identifiers (`table-alias`, `department-column`, `owner-column`) are validated; values are bound as
  quoted literals, never concatenated as raw SQL.

This provider is ORM-specific. It does not claim ORM-neutral interception, and JPA projects require a
separate data-scope provider.
<!-- forgex:end:org.forgex.data-scope.mybatis-plus -->