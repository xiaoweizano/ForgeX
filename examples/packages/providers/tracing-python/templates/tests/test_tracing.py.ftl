from tracing import OtlpHttpExporter, Tracer, format_traceparent, parse_traceparent


def test_parses_and_formats_traceparent_headers() -> None:
    header = '00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01'
    context = parse_traceparent(header)
    assert context is not None
    assert context.trace_id == '4bf92f3577b34da6a3ce929d0e0e4736'
    assert context.span_id == '00f067aa0ba902b7'
    assert format_traceparent(context) == header
    assert parse_traceparent(None) is None
    assert parse_traceparent('00-00000000000000000000000000000000-00f067aa0ba902b7-01') is None
    assert parse_traceparent('not-a-traceparent') is None


def test_links_child_spans_to_the_parent_context() -> None:
    tracer = Tracer('demo-service')
    parent = parse_traceparent('00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01')
    assert parent is not None

    child = tracer.start('orders.create', parent)
    assert child.trace_id == parent.trace_id
    assert child.parent_span_id == parent.span_id
    assert len(child.span_id) == 16

    root = tracer.start('orders.flush')
    assert root.parent_span_id is None
    assert len(root.trace_id) == 32
    assert root.trace_id != parent.trace_id


def test_exports_spans_as_otlp_http_json_batches() -> None:
    tracer = Tracer('demo-service')
    span = tracer.start('orders.create')
    span.attributes['order.id'] = 'ord-1'
    calls: list[tuple[str, str, dict]] = []

    def transport(method: str, url: str, body: object, headers: dict[str, str]) -> tuple[int, object]:
        calls.append((method, url, body))  # type: ignore[arg-type]
        return 200, None

    exporter = OtlpHttpExporter('http://collector:4318/', transport=transport)
    assert exporter.export(tracer, [span]) is True
    assert calls[0][0] == 'POST'
    assert calls[0][1] == 'http://collector:4318/v1/traces'
    payload = calls[0][2]
    assert payload['resourceSpans'][0]['resource']['attributes'][0]['value']['stringValue'] == 'demo-service'
    exported = payload['resourceSpans'][0]['scopeSpans'][0]['spans'][0]
    assert exported['traceId'] == span.trace_id
    assert exported['name'] == 'orders.create'
    assert exported['attributes'][0]['key'] == 'order.id'

    failing = OtlpHttpExporter(
        'http://collector:4318',
        transport=lambda method, url, body, headers: (503, None),
    )
    assert failing.export(tracer, [span]) is False