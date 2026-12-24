"""Health and metrics surface for the service (opt-in observability bundle)."""
from .health import HealthReport, MetricsSnapshot, ObservabilityRegistry

__all__ = ['HealthReport', 'MetricsSnapshot', 'ObservabilityRegistry']