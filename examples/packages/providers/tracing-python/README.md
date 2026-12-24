# Python Distributed Tracing provider

Implements the `distributed-tracing` capability for the Python family
(`python-pytest-service`): contributes `src/tracing/` (W3C `traceparent` parsing/formatting,
`Tracer` span creation with parent links and an OTLP/HTTP JSON `OtlpHttpExporter`) and a pytest
suite under `tests/tracing/` through the template `source` and `tests` slots, plus a README
section.