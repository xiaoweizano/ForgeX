## Observability (health and metrics)

This project includes an opt-in observability package under `src/observability/`
(`ObservabilityRegistry`): health report, counter/gauge metrics snapshot and a Prometheus text
renderer (`render_prometheus()`). Expose them from your HTTP layer and run `python -m pytest` to
execute the included test suite.