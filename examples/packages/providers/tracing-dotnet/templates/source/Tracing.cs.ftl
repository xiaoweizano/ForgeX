using System.Globalization;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace ForgeX.Services.Tracing;

/// <summary>W3C trace-context identifiers extracted from a traceparent header.</summary>
public sealed record SpanContext(string TraceId, string SpanId, string Flags);

/// <summary>One traced operation; timestamps are decimal Unix nanoseconds for OTLP JSON export.</summary>
public sealed class Span
{
    public string TraceId { get; set; } = string.Empty;

    public string SpanId { get; set; } = string.Empty;

    public string? ParentSpanId { get; set; }

    public string Name { get; set; } = string.Empty;

    public string StartTimeUnixNano { get; set; } = string.Empty;

    public string EndTimeUnixNano { get; set; } = string.Empty;

    public Dictionary<string, string> Attributes { get; } = new();
}

/// <summary>Parses and formats W3C traceparent headers.</summary>
public static class TraceContext
{
    private static readonly Regex TraceparentPattern =
        new(@"^00-([0-9a-f]{32})-([0-9a-f]{16})-([0-9a-f]{2})$", RegexOptions.Compiled);

    public static SpanContext? ParseTraceparent(string? header)
    {
        if (string.IsNullOrWhiteSpace(header))
        {
            return null;
        }
        var match = TraceparentPattern.Match(header.Trim());
        if (!match.Success)
        {
            return null;
        }
        var traceId = match.Groups[1].Value;
        var spanId = match.Groups[2].Value;
        if (traceId.All(character => character == '0') || spanId.All(character => character == '0'))
        {
            return null;
        }
        return new SpanContext(traceId, spanId, match.Groups[3].Value);
    }

    public static string FormatTraceparent(SpanContext context)
    {
        return "00-" + context.TraceId + "-" + context.SpanId + "-" + context.Flags;
    }
}

/// <summary>Creates spans linked to a W3C parent context and builds OTLP JSON payloads.</summary>
public sealed class Tracer
{
    private readonly string _serviceName;

    public Tracer(string serviceName)
    {
        _serviceName = serviceName;
    }

    public Span Start(string name, SpanContext? parent = null)
    {
        var now = (DateTimeOffset.UtcNow.ToUnixTimeMilliseconds() * 1_000_000L)
            .ToString(CultureInfo.InvariantCulture);
        return new Span
        {
            TraceId = parent is null ? RandomHex(16) : parent.TraceId,
            SpanId = RandomHex(8),
            ParentSpanId = parent?.SpanId,
            Name = name,
            StartTimeUnixNano = now,
            EndTimeUnixNano = now,
        };
    }

    public object OtlpPayload(IReadOnlyList<Span> spans)
    {
        var spanNodes = new List<Dictionary<string, object?>>();
        foreach (var span in spans)
        {
            var attributes = new List<Dictionary<string, object>>();
            foreach (var pair in span.Attributes)
            {
                attributes.Add(new Dictionary<string, object>
                {
                    ["key"] = pair.Key,
                    ["value"] = new Dictionary<string, string> { ["stringValue"] = pair.Value },
                });
            }
            var node = new Dictionary<string, object?>
            {
                ["traceId"] = span.TraceId,
                ["spanId"] = span.SpanId,
                ["name"] = span.Name,
                ["startTimeUnixNano"] = span.StartTimeUnixNano,
                ["endTimeUnixNano"] = span.EndTimeUnixNano,
                ["attributes"] = attributes,
            };
            if (span.ParentSpanId is not null)
            {
                node["parentSpanId"] = span.ParentSpanId;
            }
            spanNodes.Add(node);
        }
        return new Dictionary<string, object>
        {
            ["resourceSpans"] = new List<Dictionary<string, object>>
            {
                new()
                {
                    ["resource"] = new Dictionary<string, object>
                    {
                        ["attributes"] = new List<Dictionary<string, object>>
                        {
                            new()
                            {
                                ["key"] = "service.name",
                                ["value"] = new Dictionary<string, string> { ["stringValue"] = _serviceName },
                            },
                        },
                    },
                    ["scopeSpans"] = new List<Dictionary<string, object>>
                    {
                        new()
                        {
                            ["scope"] = new Dictionary<string, string>
                            {
                                ["name"] = "forgex.tracing",
                                ["version"] = "1.0.0",
                            },
                            ["spans"] = spanNodes,
                        },
                    },
                },
            },
        };
    }

    private static string RandomHex(int bytes)
    {
        return Convert.ToHexString(RandomNumberGenerator.GetBytes(bytes)).ToLowerInvariant();
    }
}

/// <summary>Posts OTLP/HTTP JSON span batches to a collector endpoint.</summary>
public sealed class OtlpHttpExporter
{
    private readonly string _endpoint;
    private readonly HttpClient _httpClient;

    public OtlpHttpExporter(string endpoint, HttpClient? httpClient = null)
    {
        _endpoint = endpoint.TrimEnd('/');
        _httpClient = httpClient ?? new HttpClient();
    }

    public async Task<bool> ExportAsync(
        Tracer tracer, IReadOnlyList<Span> spans, CancellationToken cancellationToken = default)
    {
        var payload = tracer.OtlpPayload(spans);
        var json = JsonSerializer.Serialize(payload, payload.GetType());
        using var content = new StringContent(json, Encoding.UTF8, "application/json");
        using var response = await _httpClient.PostAsync(
            _endpoint + "/v1/traces", content, cancellationToken);
        return response.IsSuccessStatusCode;
    }
}
