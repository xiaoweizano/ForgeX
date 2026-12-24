## Distributed tracing

This project includes an opt-in tracing package under `src/tracing/`: W3C `traceparent` parsing
and formatting (`parse_traceparent`/`format_traceparent`), a `Tracer` that creates spans with
parent links, and an `OtlpHttpExporter` that posts OTLP/HTTP JSON span batches to `/v1/traces` on
your collector endpoint. Run `python -m pytest` to execute the included test suite.