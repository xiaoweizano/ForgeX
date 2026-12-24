# Node TypeScript Distributed Tracing provider

Implements the `distributed-tracing` capability for the Node/TypeScript families
(`node-ts-service` and `node-ts-event-service`): contributes `tracing/tracing.ts` (W3C
`traceparent` parsing/formatting, `Tracer` span creation with parent links and an OTLP/HTTP JSON
`OtlpHttpExporter`) and a `node:test` suite through the template `source` slot, plus a README
section. Contributions land under `src/tracing/` (or `packages/service/src/tracing/` in the event
blueprint) and compile with the project's `npm test`.