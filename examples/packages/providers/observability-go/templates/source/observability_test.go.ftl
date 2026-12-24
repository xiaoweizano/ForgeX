package observability

import (
	"strings"
	"testing"
)

func TestHealthAndMetrics(t *testing.T) {
	registry := NewRegistry("demo-service", "0.1.0")
	registry.Increment("requests", 1)
	registry.Increment("requests", 2)
	registry.Gauge("queue_depth", 4)

	health := registry.Health()
	if health.Status != "ok" || health.Service != "demo-service" || health.Version != "0.1.0" {
		t.Fatalf("unexpected health report: %+v", health)
	}
	if health.UptimeSeconds < 0 {
		t.Fatalf("uptime must not be negative: %d", health.UptimeSeconds)
	}

	rendered := registry.RenderPrometheus()
	if !strings.Contains(rendered, "forgex_events_total{name=\"requests\"} 3\n") {
		t.Fatalf("missing counter in metrics output: %q", rendered)
	}
	if !strings.Contains(rendered, "forgex_gauge{name=\"queue_depth\"} 4\n") {
		t.Fatalf("missing gauge in metrics output: %q", rendered)
	}
}
