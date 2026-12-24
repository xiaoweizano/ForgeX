# Node TypeScript Observability provider

Implements the `metrics` capability for the Node/TypeScript families (`node-ts-service` and
`node-ts-event-service`): contributes `observability/observability.ts` (health report, counter and
gauge registry, Prometheus text renderer) and a `node:test` suite through the template `source`
slot, plus a README section. Contributions land under `src/observability/` (or
`packages/service/src/observability/` in the event blueprint) and compile with the project's
`npm test`.