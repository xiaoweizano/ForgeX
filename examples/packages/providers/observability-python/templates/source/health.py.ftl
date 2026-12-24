from __future__ import annotations

from dataclasses import dataclass
import time


@dataclass(frozen=True)
class HealthReport:
    """Payload returned by a liveness or readiness endpoint."""

    status: str
    service: str
    version: str
    uptime_seconds: int


@dataclass(frozen=True)
class MetricsSnapshot:
    """Snapshot of the recorded counters and gauges."""

    counters: dict[str, int]
    gauges: dict[str, float]


class ObservabilityRegistry:
    """In-process registry for health checks and counter/gauge metrics."""

    def __init__(self, service: str, version: str) -> None:
        self._service = service
        self._version = version
        self._started_at = time.monotonic()
        self._counters: dict[str, int] = {}
        self._gauges: dict[str, float] = {}

    def increment(self, name: str, delta: int = 1) -> None:
        self._counters[name] = self._counters.get(name, 0) + delta

    def gauge(self, name: str, value: float) -> None:
        self._gauges[name] = value

    def health(self) -> HealthReport:
        return HealthReport(
            status='ok',
            service=self._service,
            version=self._version,
            uptime_seconds=int(time.monotonic() - self._started_at),
        )

    def metrics(self) -> MetricsSnapshot:
        return MetricsSnapshot(counters=dict(self._counters), gauges=dict(self._gauges))

    def render_prometheus(self) -> str:
        lines = [
            'forgex_events_total{name="' + name + '"} ' + str(value)
            for name, value in self._counters.items()
        ]
        lines.extend(
            'forgex_gauge{name="' + name + '"} ' + str(value)
            for name, value in self._gauges.items()
        )
        return ''.join(line + '\n' for line in lines)