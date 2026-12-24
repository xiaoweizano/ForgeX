/**
 * Health and metrics surface for the service (opt-in observability bundle).
 * Expose health() and renderPrometheus() from your HTTP layer.
 */
export interface HealthReport {
  status: 'ok';
  service: string;
  version: string;
  uptimeSeconds: number;
}

export interface MetricsSnapshot {
  counters: Record<string, number>;
  gauges: Record<string, number>;
}

export class ObservabilityRegistry {
  private readonly startedAt = Date.now();
  private readonly counters = new Map<string, number>();
  private readonly gauges = new Map<string, number>();
  private readonly service: string;
  private readonly version: string;

  constructor(service: string, version: string) {
    this.service = service;
    this.version = version;
  }

  increment(name: string, delta = 1): void {
    this.counters.set(name, (this.counters.get(name) ?? 0) + delta);
  }

  gauge(name: string, value: number): void {
    this.gauges.set(name, value);
  }

  health(): HealthReport {
    return {
      status: 'ok',
      service: this.service,
      version: this.version,
      uptimeSeconds: Math.round((Date.now() - this.startedAt) / 1000),
    };
  }

  metrics(): MetricsSnapshot {
    return {
      counters: Object.fromEntries(this.counters),
      gauges: Object.fromEntries(this.gauges),
    };
  }

  renderPrometheus(): string {
    const lines: string[] = [];
    for (const [name, value] of this.counters) {
      lines.push('forgex_events_total{name="' + name + '"} ' + value);
    }
    for (const [name, value] of this.gauges) {
      lines.push('forgex_gauge{name="' + name + '"} ' + value);
    }
    return lines.join('\n') + (lines.length > 0 ? '\n' : '');
  }
}