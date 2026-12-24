from __future__ import annotations

from dataclasses import dataclass, field
import json
import secrets
import time
from typing import Any, Callable
import urllib.error
import urllib.request

Transport = Callable[[str, str, Any, dict[str, str]], tuple[int, Any]]


@dataclass(frozen=True)
class SpanContext:
    """W3C trace-context identifiers extracted from a traceparent header."""

    trace_id: str
    span_id: str
    flags: str


@dataclass
class Span:
    """One span; timestamps are decimal Unix nanoseconds for OTLP JSON export."""

    trace_id: str
    span_id: str
    parent_span_id: str | None
    name: str
    start_time_unix_nano: str
    end_time_unix_nano: str
    attributes: dict[str, str] = field(default_factory=dict)


def parse_traceparent(header: str | None) -> SpanContext | None:
    """Parses a W3C ``traceparent`` header, returning None when it is invalid."""
    if header is None:
        return None
    parts = header.strip().split('-')
    if len(parts) != 4 or parts[0] != '00':
        return None
    trace_id, span_id, flags = parts[1], parts[2], parts[3]
    if len(trace_id) != 32 or len(span_id) != 16 or len(flags) != 2:
        return None
    if any(character not in '0123456789abcdef' for character in trace_id + span_id + flags):
        return None
    if set(trace_id) == {'0'} or set(span_id) == {'0'}:
        return None
    return SpanContext(trace_id=trace_id, span_id=span_id, flags=flags)


def format_traceparent(context: SpanContext) -> str:
    return '00-' + context.trace_id + '-' + context.span_id + '-' + context.flags


class Tracer:
    """Creates spans linked to a W3C parent context and builds OTLP JSON payloads."""

    def __init__(self, service_name: str) -> None:
        self._service_name = service_name

    def start(self, name: str, parent: SpanContext | None = None) -> Span:
        now = str(time.time_ns())
        return Span(
            trace_id=secrets.token_hex(16) if parent is None else parent.trace_id,
            span_id=secrets.token_hex(8),
            parent_span_id=None if parent is None else parent.span_id,
            name=name,
            start_time_unix_nano=now,
            end_time_unix_nano=now,
        )

    def otlp_payload(self, spans: list[Span]) -> dict[str, Any]:
        exported: list[dict[str, Any]] = []
        for span in spans:
            item: dict[str, Any] = {
                'traceId': span.trace_id,
                'spanId': span.span_id,
                'name': span.name,
                'startTimeUnixNano': span.start_time_unix_nano,
                'endTimeUnixNano': span.end_time_unix_nano,
                'attributes': [
                    {'key': key, 'value': {'stringValue': value}}
                    for key, value in span.attributes.items()
                ],
            }
            if span.parent_span_id is not None:
                item['parentSpanId'] = span.parent_span_id
            exported.append(item)
        return {
            'resourceSpans': [
                {
                    'resource': {
                        'attributes': [
                            {'key': 'service.name', 'value': {'stringValue': self._service_name}}
                        ]
                    },
                    'scopeSpans': [
                        {
                            'scope': {'name': 'forgex.tracing', 'version': '1.0.0'},
                            'spans': exported,
                        }
                    ],
                }
            ]
        }


def _default_transport(method: str, url: str, body: Any, headers: dict[str, str]) -> tuple[int, Any]:
    data = json.dumps(body).encode('utf-8')
    request = urllib.request.Request(url, data=data, headers=headers, method=method)
    try:
        with urllib.request.urlopen(request) as response:
            return response.status, None
    except urllib.error.HTTPError as error:
        return error.code, None


class OtlpHttpExporter:
    """Posts OTLP/HTTP JSON span batches to a collector endpoint."""

    def __init__(self, endpoint: str, transport: Transport | None = None) -> None:
        self._endpoint = endpoint.rstrip('/')
        self._transport = transport if transport is not None else _default_transport

    def export(self, tracer: Tracer, spans: list[Span]) -> bool:
        status, _ = self._transport(
            'POST',
            self._endpoint + '/v1/traces',
            tracer.otlp_payload(spans),
            {'Content-Type': 'application/json'},
        )
        return 200 <= status < 300