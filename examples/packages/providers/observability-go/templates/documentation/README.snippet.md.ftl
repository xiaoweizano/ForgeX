## Observability (health and metrics)

This project includes an opt-in observability package under `cmd/service/observability/`
(`Registry`): health report (`Health()`), counter/gauge metrics (`Increment`, `Gauge`) and a
deterministic Prometheus text renderer (`RenderPrometheus()`). Expose them from your HTTP handlers
and run `go test ./...` to execute the included test suite.