## Distributed tracing

This project includes an opt-in tracing package under `cmd/service/tracing/`: W3C `traceparent`
parsing and formatting (`ParseTraceparent`/`FormatTraceparent`), a `Tracer` that creates spans
with parent links, and an `OtlpHTTPExporter` that posts OTLP/HTTP JSON span batches to
`/v1/traces` on your collector endpoint. Run `go test ./...` to execute the included test suite.