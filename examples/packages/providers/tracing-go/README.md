# Go Distributed Tracing provider

Implements the `distributed-tracing` capability for the Go family (`go-http-service`): contributes
`cmd/service/tracing/` (W3C `traceparent` parsing/formatting, `Tracer` span creation with parent
links and an OTLP/HTTP JSON `OtlpHTTPExporter`) and a `go test` suite through the template
`source` slot, plus a README section. The Go family is `declared` — output is verified with
`gofmt -l`/`gofmt -e` while the local Go toolchain cannot compile its own standard library.