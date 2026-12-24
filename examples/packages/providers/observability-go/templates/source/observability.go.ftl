// Package observability provides a small health and metrics surface for the service.
package observability

import (
	"fmt"
	"sort"
	"strings"
	"sync"
	"time"
)

// HealthReport is the payload returned by a liveness or readiness endpoint.
type HealthReport struct {
	Status        string `json:"status"`
	Service       string `json:"service"`
	Version       string `json:"version"`
	UptimeSeconds int64  `json:"uptimeSeconds"`
}

// Registry tracks counters and gauges and renders them in Prometheus text format.
type Registry struct {
	mu        sync.Mutex
	service   string
	version   string
	startedAt time.Time
	counters  map[string]int64
	gauges    map[string]float64
}

// NewRegistry creates a registry for the given service name and version.
func NewRegistry(service, version string) *Registry {
	return &Registry{
		service:   service,
		version:   version,
		startedAt: time.Now(),
		counters:  map[string]int64{},
		gauges:    map[string]float64{},
	}
}

// Increment adds delta to the named counter.
func (r *Registry) Increment(name string, delta int64) {
	r.mu.Lock()
	defer r.mu.Unlock()
	r.counters[name] += delta
}

// Gauge sets the named gauge to value.
func (r *Registry) Gauge(name string, value float64) {
	r.mu.Lock()
	defer r.mu.Unlock()
	r.gauges[name] = value
}

// Health returns the current health report.
func (r *Registry) Health() HealthReport {
	return HealthReport{
		Status:        "ok",
		Service:       r.service,
		Version:       r.version,
		UptimeSeconds: int64(time.Since(r.startedAt).Seconds()),
	}
}

// RenderPrometheus renders counters and gauges in deterministic Prometheus text format.
func (r *Registry) RenderPrometheus() string {
	r.mu.Lock()
	defer r.mu.Unlock()
	var builder strings.Builder
	counterNames := make([]string, 0, len(r.counters))
	for name := range r.counters {
		counterNames = append(counterNames, name)
	}
	sort.Strings(counterNames)
	for _, name := range counterNames {
		fmt.Fprintf(&builder, "forgex_events_total{name=%q} %d\n", name, r.counters[name])
	}
	gaugeNames := make([]string, 0, len(r.gauges))
	for name := range r.gauges {
		gaugeNames = append(gaugeNames, name)
	}
	sort.Strings(gaugeNames)
	for _, name := range gaugeNames {
		fmt.Fprintf(&builder, "forgex_gauge{name=%q} %g\n", name, r.gauges[name])
	}
	return builder.String()
}
