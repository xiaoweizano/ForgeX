import test from 'node:test';
import assert from 'node:assert/strict';

import { ObservabilityRegistry } from './observability';

test('reports health and renders counters and gauges in Prometheus text format', () => {
  const registry = new ObservabilityRegistry('demo-service', '0.1.0');
  registry.increment('requests');
  registry.increment('requests', 2);
  registry.gauge('queue_depth', 4);

  const health = registry.health();
  assert.equal(health.status, 'ok');
  assert.equal(health.service, 'demo-service');
  assert.ok(health.uptimeSeconds >= 0);

  assert.deepEqual(registry.metrics().counters, { requests: 3 });
  assert.deepEqual(registry.metrics().gauges, { queue_depth: 4 });
  assert.equal(
    registry.renderPrometheus(),
    'forgex_events_total{name="requests"} 3\nforgex_gauge{name="queue_depth"} 4\n',
  );
});