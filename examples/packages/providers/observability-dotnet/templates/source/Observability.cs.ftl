using System.Globalization;
using System.Text;

namespace ForgeX.Services.Observability;

/// <summary>Payload returned by a liveness or readiness endpoint.</summary>
public sealed record HealthReport(string Status, string Service, string Version, long UptimeSeconds);

/// <summary>In-process registry for health checks and counter/gauge metrics.</summary>
public sealed class ObservabilityRegistry
{
    private readonly string _service;
    private readonly string _version;
    private readonly DateTimeOffset _startedAt = DateTimeOffset.UtcNow;
    private readonly SortedDictionary<string, long> _counters = new(StringComparer.Ordinal);
    private readonly SortedDictionary<string, double> _gauges = new(StringComparer.Ordinal);

    public ObservabilityRegistry(string service, string version)
    {
        _service = service;
        _version = version;
    }

    public void Increment(string name, long delta = 1)
    {
        _counters.TryGetValue(name, out var current);
        _counters[name] = current + delta;
    }

    public void Gauge(string name, double value)
    {
        _gauges[name] = value;
    }

    public HealthReport Health()
    {
        var uptime = (long)(DateTimeOffset.UtcNow - _startedAt).TotalSeconds;
        return new HealthReport("ok", _service, _version, uptime);
    }

    public string RenderPrometheus()
    {
        var builder = new StringBuilder();
        foreach (var pair in _counters)
        {
            builder.Append("forgex_events_total{name=\"")
                .Append(pair.Key)
                .Append("\"} ")
                .Append(pair.Value)
                .Append('\n');
        }
        foreach (var pair in _gauges)
        {
            builder.Append("forgex_gauge{name=\"")
                .Append(pair.Key)
                .Append("\"} ")
                .Append(pair.Value.ToString(CultureInfo.InvariantCulture))
                .Append('\n');
        }
        return builder.ToString();
    }
}
