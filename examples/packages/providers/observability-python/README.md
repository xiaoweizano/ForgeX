# Python Observability provider

Implements the `metrics` capability for the Python family (`python-pytest-service`): contributes
`src/observability/` (`ObservabilityRegistry` with health report, counter/gauge metrics and
Prometheus text rendering) and a pytest suite under `tests/observability/` through the template
`source` and `tests` slots, plus a README section.

Needs the `source`, `tests` and `documentation` slots.