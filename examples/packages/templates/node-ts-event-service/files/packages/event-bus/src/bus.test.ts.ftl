import test from 'node:test';
import assert from 'node:assert/strict';

import { EventBus } from './bus';

test('delivers published events to every subscriber and supports unsubscribe', async () => {
  const bus = new EventBus();
  const seen: string[] = [];
  const unsubscribe = bus.subscribe<{ id: string }>('order.created', 'audit', (event) => {
    seen.push('audit:' + event.payload.id);
  });
  bus.subscribe<{ id: string }>('order.created', 'mailer', (event) => {
    seen.push('mailer:' + event.payload.id);
  });

  const result = await bus.publish('order.created', { id: 'o-1' });
  assert.equal(result.delivered, 2);
  assert.equal(result.failed, 0);
  assert.deepEqual(seen, ['audit:o-1', 'mailer:o-1']);

  unsubscribe();
  await bus.publish('order.created', { id: 'o-2' });
  assert.deepEqual(seen, ['audit:o-1', 'mailer:o-1', 'mailer:o-2']);
});

test('isolates failing handlers and records dead letters', async () => {
  const bus = new EventBus();
  bus.subscribe('order.created', 'broken', () => {
    throw new Error('boom');
  });
  bus.subscribe('order.created', 'healthy', () => undefined);

  const result = await bus.publish('order.created', { id: 'o-3' });

  assert.equal(result.delivered, 1);
  assert.equal(result.failed, 1);
  assert.equal(bus.deadLetterCount(), 1);
  assert.equal(bus.deadLettersSnapshot()[0].handler, 'broken');
  assert.equal(bus.deadLettersSnapshot()[0].error, 'boom');
});

test('publishes unique envelopes with a timestamp', async () => {
  const bus = new EventBus();
  const ids: string[] = [];
  bus.subscribe('ping', 'collector', (event) => {
    ids.push(event.id);
    assert.equal(event.type, 'ping');
    assert.match(event.occurredAt, /^\d{4}-\d{2}-\d{2}T/);
  });
  const first = await bus.publish('ping', {});
  const second = await bus.publish('ping', {});
  assert.equal(ids.length, 2);
  assert.notEqual(first.eventId, second.eventId);
});
