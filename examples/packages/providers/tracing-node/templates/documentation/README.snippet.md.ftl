## Distributed tracing

This project includes an opt-in tracing module under the service source tree
(`tracing/tracing.ts`): W3C `traceparent` parsing and formatting
(`parseTraceparent`/`formatTraceparent`), a `Tracer` that creates spans with parent links, and an
`OtlpHttpExporter` that posts OTLP/HTTP JSON span batches to `/v1/traces` on your collector
endpoint. Run `npm test` to execute the included test suite.