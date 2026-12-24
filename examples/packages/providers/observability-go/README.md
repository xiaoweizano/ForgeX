# Go Observability provider

Implements the `metrics` capability for the Go family (`go-http-service`): contributes
`cmd/service/observability/` (`Registry` with health report, counter/gauge metrics and sorted
Prometheus text rendering) and a `go test` suite through the template `source` slot, plus a README
section.

Needs the `source` and `documentation` slots.