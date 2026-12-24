import test from 'node:test';
import assert from 'node:assert/strict';

import { EventBus } from '${project.artifactId}-event-bus';
import { registerOrderHandlers } from './handlers/order-handlers';

test('routes order.created events through the default handlers', async () => {
  const bus = new EventBus();
  const context = registerOrderHandlers(bus);

  const result = await bus.publish('order.created', { orderId: 'ord-42', total: 10 });

  assert.equal(result.delivered, 2);
  assert.equal(result.failed, 0);
  assert.equal(context.auditLog.length, 1);
  assert.equal(context.auditLog[0].payload.orderId, 'ord-42');
});
