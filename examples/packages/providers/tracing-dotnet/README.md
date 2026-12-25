# .NET Distributed Tracing provider

Implements the `distributed-tracing` capability for the .NET family (`dotnet-web-api`):
contributes `Services/Tracing/Tracing.cs` (W3C `traceparent` parsing/formatting, `Tracer` span
creation with parent links and an OTLP/HTTP JSON `OtlpHttpExporter`) through the template `source`
slot, plus a README section.