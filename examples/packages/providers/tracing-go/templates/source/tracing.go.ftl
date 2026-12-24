// Package tracing provides W3C trace-context propagation and OTLP/HTTP JSON export for the service.
package tracing

import (
	"bytes"
	"context"
	"crypto/rand"
	"encoding/hex"
	"encoding/json"
	"io"
	"net/http"
	"strconv"
	"strings"
	"time"
)

// SpanContext holds the W3C trace-context identifiers extracted from a traceparent header.
type SpanContext struct {
	TraceID string
	SpanID  string
	Flags   string
}

// Span is one traced operation; timestamps are decimal Unix nanoseconds for OTLP JSON export.
type Span struct {
	TraceID           string
	SpanID            string
	ParentSpanID      string
	Name              string
	StartTimeUnixNano string
	EndTimeUnixNano   string
	Attributes        map[string]string
}

// ParseTraceparent parses a W3C traceparent header; ok is false when the header is invalid.
func ParseTraceparent(header string) (SpanContext, bool) {
	parts := strings.Split(strings.TrimSpace(header), "-")
	if len(parts) != 4 || parts[0] != "00" {
		return SpanContext{}, false
	}
	traceID, spanID, flags := parts[1], parts[2], parts[3]
	if len(traceID) != 32 || len(spanID) != 16 || len(flags) != 2 {
		return SpanContext{}, false
	}
	if !isLowerHex(traceID + spanID + flags) {
		return SpanContext{}, false
	}
	if isZeroID(traceID) || isZeroID(spanID) {
		return SpanContext{}, false
	}
	return SpanContext{TraceID: traceID, SpanID: spanID, Flags: flags}, true
}

// FormatTraceparent renders a W3C traceparent header.
func FormatTraceparent(spanContext SpanContext) string {
	return "00-" + spanContext.TraceID + "-" + spanContext.SpanID + "-" + spanContext.Flags
}

func isLowerHex(value string) bool {
	for _, character := range value {
		if (character < '0' || character > '9') && (character < 'a' || character > 'f') {
			return false
		}
	}
	return true
}

func isZeroID(value string) bool {
	return strings.Trim(value, "0") == ""
}

func randomHex(size int) string {
	buffer := make([]byte, size)
	if _, err := rand.Read(buffer); err != nil {
		panic(err)
	}
	return hex.EncodeToString(buffer)
}

// Tracer creates spans linked to a W3C parent context and builds OTLP JSON payloads.
type Tracer struct {
	serviceName string
}

// NewTracer creates a tracer for the given service name.
func NewTracer(serviceName string) *Tracer {
	return &Tracer{serviceName: serviceName}
}

// Start creates a span; when parent is non-nil the trace id is inherited and the parent linked.
func (t *Tracer) Start(name string, parent *SpanContext) Span {
	now := strconv.FormatInt(time.Now().UnixNano(), 10)
	span := Span{
		TraceID:           randomHex(16),
		SpanID:            randomHex(8),
		Name:              name,
		StartTimeUnixNano: now,
		EndTimeUnixNano:   now,
		Attributes:        map[string]string{},
	}
	if parent != nil {
		span.TraceID = parent.TraceID
		span.ParentSpanID = parent.SpanID
	}
	return span
}

// OtlpPayload builds an OTLP/HTTP JSON ExportTraceServiceRequest for the spans.
func (t *Tracer) OtlpPayload(spans []Span) map[string]any {
	exported := make([]map[string]any, 0, len(spans))
	for _, span := range spans {
		attributes := make([]map[string]any, 0, len(span.Attributes))
		for key, value := range span.Attributes {
			attributes = append(attributes, map[string]any{
				"key":   key,
				"value": map[string]any{"stringValue": value},
			})
		}
		item := map[string]any{
			"traceId":           span.TraceID,
			"spanId":            span.SpanID,
			"name":              span.Name,
			"startTimeUnixNano": span.StartTimeUnixNano,
			"endTimeUnixNano":   span.EndTimeUnixNano,
			"attributes":        attributes,
		}
		if span.ParentSpanID != "" {
			item["parentSpanId"] = span.ParentSpanID
		}
		exported = append(exported, item)
	}
	return map[string]any{
		"resourceSpans": []map[string]any{
			{
				"resource": map[string]any{
					"attributes": []map[string]any{
						{"key": "service.name", "value": map[string]any{"stringValue": t.serviceName}},
					},
				},
				"scopeSpans": []map[string]any{
					{
						"scope": map[string]any{"name": "forgex.tracing", "version": "1.0.0"},
						"spans": exported,
					},
				},
			},
		},
	}
}

// HTTPDoer is the subset of *http.Client used by the exporter.
type HTTPDoer interface {
	Do(request *http.Request) (*http.Response, error)
}

// OtlpHTTPExporter posts OTLP/HTTP JSON span batches to a collector endpoint.
type OtlpHTTPExporter struct {
	endpoint string
	client   HTTPDoer
}

// NewOtlpHTTPExporter creates an exporter; a nil client defaults to http.DefaultClient.
func NewOtlpHTTPExporter(endpoint string, client HTTPDoer) *OtlpHTTPExporter {
	if client == nil {
		client = http.DefaultClient
	}
	return &OtlpHTTPExporter{endpoint: strings.TrimRight(endpoint, "/"), client: client}
}

// Export posts the spans to /v1/traces and reports whether the collector accepted them.
func (e *OtlpHTTPExporter) Export(ctx context.Context, tracer *Tracer, spans []Span) (bool, error) {
	payload, err := json.Marshal(tracer.OtlpPayload(spans))
	if err != nil {
		return false, err
	}
	request, err := http.NewRequestWithContext(
		ctx, http.MethodPost, e.endpoint+"/v1/traces", bytes.NewReader(payload))
	if err != nil {
		return false, err
	}
	request.Header.Set("Content-Type", "application/json")
	response, err := e.client.Do(request)
	if err != nil {
		return false, err
	}
	defer response.Body.Close()
	_, _ = io.Copy(io.Discard, response.Body)
	if response.StatusCode < http.StatusOK || response.StatusCode >= http.StatusMultipleChoices {
		return false, nil
	}
	return true, nil
}
