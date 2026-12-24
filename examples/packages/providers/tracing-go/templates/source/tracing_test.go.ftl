package tracing

import (
	"context"
	"encoding/json"
	"io"
	"net/http"
	"net/http/httptest"
	"strings"
	"testing"
)

func TestTraceparentRoundTrip(t *testing.T) {
	header := "00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01"
	parsed, ok := ParseTraceparent(header)
	if !ok || parsed.TraceID != "4bf92f3577b34da6a3ce929d0e0e4736" || parsed.SpanID != "00f067aa0ba902b7" {
		t.Fatalf("unexpected context: %+v ok=%v", parsed, ok)
	}
	if FormatTraceparent(parsed) != header {
		t.Fatalf("round trip mismatch: %s", FormatTraceparent(parsed))
	}
	if _, ok := ParseTraceparent("00-00000000000000000000000000000000-00f067aa0ba902b7-01"); ok {
		t.Fatal("all-zero trace id must be rejected")
	}
	if _, ok := ParseTraceparent("not-a-traceparent"); ok {
		t.Fatal("malformed header must be rejected")
	}
}

func TestStartLinksChildToParent(t *testing.T) {
	tracer := NewTracer("demo-service")
	parent, _ := ParseTraceparent("00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01")
	child := tracer.Start("orders.create", &parent)
	if child.TraceID != parent.TraceID || child.ParentSpanID != parent.SpanID || len(child.SpanID) != 16 {
		t.Fatalf("unexpected child span: %+v", child)
	}
	root := tracer.Start("orders.flush", nil)
	if root.ParentSpanID != "" || len(root.TraceID) != 32 || root.TraceID == parent.TraceID {
		t.Fatalf("unexpected root span: %+v", root)
	}
}

func TestExportPostsOtlpJson(t *testing.T) {
	var requestPath, requestBody string
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		requestPath = r.URL.Path
		body, _ := io.ReadAll(r.Body)
		requestBody = string(body)
		w.WriteHeader(http.StatusOK)
	}))
	defer server.Close()

	tracer := NewTracer("demo-service")
	span := tracer.Start("orders.create", nil)
	span.Attributes["order.id"] = "ord-1"
	exporter := NewOtlpHTTPExporter(server.URL+"/", server.Client())
	ok, err := exporter.Export(context.Background(), tracer, []Span{span})
	if err != nil || !ok {
		t.Fatalf("export failed: ok=%v err=%v", ok, err)
	}
	if requestPath != "/v1/traces" {
		t.Fatalf("unexpected path: %s", requestPath)
	}
	var payload map[string]any
	if err := json.Unmarshal([]byte(requestBody), &payload); err != nil {
		t.Fatalf("payload is not JSON: %v", err)
	}
	if !strings.Contains(requestBody, "demo-service") || !strings.Contains(requestBody, span.SpanID) {
		t.Fatalf("payload missing service or span: %s", requestBody)
	}
}

func TestExportReportsRejectedBatch(t *testing.T) {
	server := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.WriteHeader(http.StatusServiceUnavailable)
	}))
	defer server.Close()

	tracer := NewTracer("demo-service")
	ok, err := NewOtlpHTTPExporter(server.URL, server.Client()).
		Export(context.Background(), tracer, []Span{tracer.Start("orders.create", nil)})
	if err != nil || ok {
		t.Fatalf("expected rejected batch: ok=%v err=%v", ok, err)
	}
}
