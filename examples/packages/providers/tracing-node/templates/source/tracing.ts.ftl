import { randomBytes } from 'node:crypto';

/**
 * W3C trace-context propagation and OTLP/HTTP JSON export for the service
 * (opt-in distributed tracing bundle).
 */
export interface SpanContext {
  traceId: string;
  spanId: string;
  flags: string;
}

export interface Span {
  traceId: string;
  spanId: string;
  parentSpanId: string | null;
  name: string;
  startTimeUnixNano: string;
  endTimeUnixNano: string;
  attributes: Record<string, string>;
}

const TRACEPARENT = /^00-([0-9a-f]{32})-([0-9a-f]{16})-([0-9a-f]{2})$/;

export function parseTraceparent(header: string | null | undefined): SpanContext | null {
  if (header === null || header === undefined) {
    return null;
  }
  const match = TRACEPARENT.exec(header.trim());
  if (match === null) {
    return null;
  }
  const traceId = match[1];
  const spanId = match[2];
  if (/^0+$/.test(traceId) || /^0+$/.test(spanId)) {
    return null;
  }
  return { traceId, spanId, flags: match[3] };
}

export function formatTraceparent(context: SpanContext): string {
  return '00-' + context.traceId + '-' + context.spanId + '-' + context.flags;
}

function nowUnixNano(): string {
  return (BigInt(Date.now()) * 1_000_000n).toString();
}

export class Tracer {
  private readonly serviceName: string;

  constructor(serviceName: string) {
    this.serviceName = serviceName;
  }

  start(name: string, parent: SpanContext | null = null): Span {
    const now = nowUnixNano();
    return {
      traceId: parent === null ? randomBytes(16).toString('hex') : parent.traceId,
      spanId: randomBytes(8).toString('hex'),
      parentSpanId: parent === null ? null : parent.spanId,
      name,
      startTimeUnixNano: now,
      endTimeUnixNano: now,
      attributes: {},
    };
  }

  contextOf(span: Span): SpanContext {
    return { traceId: span.traceId, spanId: span.spanId, flags: '01' };
  }

  otlpPayload(spans: Span[]): Record<string, unknown> {
    return {
      resourceSpans: [
        {
          resource: {
            attributes: [{ key: 'service.name', value: { stringValue: this.serviceName } }],
          },
          scopeSpans: [
            {
              scope: { name: 'forgex.tracing', version: '1.0.0' },
              spans: spans.map((span) => ({
                traceId: span.traceId,
                spanId: span.spanId,
                ...(span.parentSpanId === null ? {} : { parentSpanId: span.parentSpanId }),
                name: span.name,
                startTimeUnixNano: span.startTimeUnixNano,
                endTimeUnixNano: span.endTimeUnixNano,
                attributes: Object.entries(span.attributes).map(([key, value]) => ({
                  key,
                  value: { stringValue: value },
                })),
              })),
            },
          ],
        },
      ],
    };
  }
}

export class OtlpHttpExporter {
  private readonly endpoint: string;
  private readonly fetchImpl: typeof fetch;

  constructor(endpoint: string, fetchImpl: typeof fetch = fetch) {
    this.endpoint = endpoint.replace(/\/+$/, '');
    this.fetchImpl = fetchImpl;
  }

  async export(tracer: Tracer, spans: Span[]): Promise<boolean> {
    const response = await this.fetchImpl(this.endpoint + '/v1/traces', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify(tracer.otlpPayload(spans)),
    });
    return response.ok;
  }
}