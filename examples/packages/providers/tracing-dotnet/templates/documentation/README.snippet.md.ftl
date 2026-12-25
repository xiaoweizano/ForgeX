## Distributed tracing

This project includes an opt-in tracing module under `Services/Tracing/`: W3C `traceparent`
parsing and formatting (`TraceContext.ParseTraceparent`/`FormatTraceparent`), a `Tracer` that
creates spans with parent links, and an `OtlpHttpExporter` that posts OTLP/HTTP JSON span batches
to `/v1/traces` on your collector endpoint.
