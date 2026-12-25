## Observability (health and metrics)

This project includes an opt-in observability module under `Services/Observability/`
(`ObservabilityRegistry`): health report (`Health()`), counter/gauge metrics (`Increment`,
`Gauge`) and ordered Prometheus text rendering (`RenderPrometheus()`). Expose them from your HTTP
endpoints as needed.
