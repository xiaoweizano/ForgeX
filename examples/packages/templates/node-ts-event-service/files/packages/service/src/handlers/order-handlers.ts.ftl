import { EventBus, type EventEnvelope } from '${project.artifactId}-event-bus';

export interface OrderCreatedPayload {
  orderId: string;
  total: number;
}

export interface HandlerContext {
  auditLog: EventEnvelope<OrderCreatedPayload>[];
}

/**
 * Registers the blueprint's example handlers for `order.created`: an audit trail keeps every
 * delivered envelope and a notifier logs where the notification would be sent. Provider-contributed
 * handlers live next to this file and register the same way.
 */
export function registerOrderHandlers(bus: EventBus): HandlerContext {
  const auditLog: EventEnvelope<OrderCreatedPayload>[] = [];
  bus.subscribe<OrderCreatedPayload>('order.created', 'order-audit-log', (event) => {
    auditLog.push(event);
  });
  bus.subscribe<OrderCreatedPayload>('order.created', 'order-notifier', (event) => {
    console.log(
      'order notification queued for ' + event.payload.orderId + ' (total ' + event.payload.total + ')',
    );
  });
  return { auditLog };
}
