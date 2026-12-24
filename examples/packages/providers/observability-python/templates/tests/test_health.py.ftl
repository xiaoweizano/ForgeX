from observability import ObservabilityRegistry


def test_reports_health_and_renders_counters_and_gauges() -> None:
    registry = ObservabilityRegistry('demo-service', '0.1.0')
    registry.increment('requests')
    registry.increment('requests', 2)
    registry.gauge('queue_depth', 4)

    health = registry.health()
    assert health.status == 'ok'
    assert health.service == 'demo-service'
    assert health.uptime_seconds >= 0

    metrics = registry.metrics()
    assert metrics.counters == {'requests': 3}
    assert metrics.gauges == {'queue_depth': 4}
    assert registry.render_prometheus() == (
        'forgex_events_total{name="requests"} 3\n'
        'forgex_gauge{name="queue_depth"} 4\n'
    )