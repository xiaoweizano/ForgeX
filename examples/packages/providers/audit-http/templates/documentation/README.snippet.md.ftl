<!-- forgex:begin:org.forgex.audit.http -->
## Audit Trail

Every mutating `/api/**` call and every login attempt is recorded into `audit_record` with actor,
action, resource, source IP and outcome. `GET /api/audit/records` is the auditor-facing query API
(filters: `actor`, `action`, `outcome`; paginated).

### Security notes

- Credentials are never stored: login audits record the endpoint outcome only, and any
  `password=…`-style fragments in recorded values are masked before persistence.
- Actor attribution uses the standard servlet remote user; Spring Security populates it
  automatically. Providers with custom principals can record richer actors through `AuditService`.
- Audit records are retained for the configured `forgex.audit.retention-days`; schedule the purge
  job appropriate to your database.
- The audit query endpoint is authenticated like every other API route.
<!-- forgex:end:org.forgex.audit.http -->
