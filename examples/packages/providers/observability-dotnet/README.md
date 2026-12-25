# .NET Observability provider

Implements the `metrics` capability for the .NET family (`dotnet-web-api`): contributes
`Services/Observability/Observability.cs` (`ObservabilityRegistry` with `Health()`, `Increment`,
`Gauge` and ordered Prometheus text rendering) through the template `source` slot, plus a README
section.