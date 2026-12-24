## Observability (health and metrics)

This project includes an opt-in observability module under the service source tree
(`observability/observability.ts`): `ObservabilityRegistry` exposes a health report (`health()`),
a counter/gauge metrics snapshot (`metrics()`) and a Prometheus text renderer
(`renderPrometheus()`). Expose them from your HTTP layer and run `npm test` to execute the
included test suite.