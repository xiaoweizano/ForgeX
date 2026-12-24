import test from 'node:test';
import assert from 'node:assert/strict';

import { formatTraceparent, OtlpHttpExporter, parseTraceparent, Tracer } from './tracing';

test('parses and formats W3C traceparent headers', () => {
  const header = '00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01';
  const context = parseTraceparent(header);
  assert.deepEqual(context, {
    traceId: '4bf92f3577b34da6a3ce929d0e0e4736',
    spanId: '00f067aa0ba902b7',
    flags: '01',
  });
  assert.equal(formatTraceparent(context!), header);
  assert.equal(parseTraceparent(null), null);
  assert.equal(parseTraceparent('00-00000000000000000000000000000000-00f067aa0ba902b7-01'), null);
  assert.equal(parseTraceparent('not-a-traceparent'), null);
});

test('keeps the trace id of a parent context and links the parent span', () => {
  const tracer = new Tracer('demo-service');
  const parent = parseTraceparent('00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01')!;
  const span = tracer.start('orders.create', parent);
  assert.equal(span.traceId, parent.traceId);
  assert.equal(span.parentSpanId, parent.spanId);
  assert.match(span.spanId, /^[0-9a-f]{16}$/);
  assert.match(span.startTimeUnixNano, /^[0-9]+$/);

  const root = tracer.start('orders.flush');
  assert.equal(root.parentSpanId, null);
  assert.match(root.traceId, /^[0-9a-f]{32}$/);
  assert.notEqual(root.traceId, parent.traceId);
});

test('exports spans as OTLP/HTTP JSON batches', async () => {
  const tracer = new Tracer('demo-service');
  const span = tracer.start('orders.create');
  span.attributes['order.id'] = 'ord-1';
  const calls: Array<{ url: string; body: string }> = [];
  const exporter = new OtlpHttpExporter('http://collector:4318/', async (input, init) => {
    calls.push({ url: String(input), body: String(init?.body) });
    return new Response(null, { status: 200 });
  });

  assert.equal(await exporter.export(tracer, [span]), true);
  assert.equal(calls.length, 1);
  assert.equal(calls[0].url, 'http://collector:4318/v1/traces');
  const payload = JSON.parse(calls[0].body);
  assert.equal(payload.resourceSpans[0].resource.attributes[0].value.stringValue, 'demo-service');
  const exported = payload.resourceSpans[0].scopeSpans[0].spans[0];
  assert.equal(exported.traceId, span.traceId);
  assert.equal(exported.spanId, span.spanId);
  assert.equal(exported.name, 'orders.create');
  assert.equal(exported.attributes[0].key, 'order.id');
  assert.equal(exported.attributes[0].value.stringValue, 'ord-1');

  const failing = new OtlpHttpExporter('http://collector:4318', async () => new Response(null, { status: 503 }));
  assert.equal(await failing.export(tracer, [span]), false);
});