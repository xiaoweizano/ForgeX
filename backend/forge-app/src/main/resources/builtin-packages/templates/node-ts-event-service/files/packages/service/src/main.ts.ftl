import { EventBus } from '${project.artifactId}-event-bus';
import { registerOrderHandlers, type OrderCreatedPayload } from './handlers/order-handlers';

export async function main(): Promise<void> {
  const bus = new EventBus();
  const context = registerOrderHandlers(bus);
  const result = await bus.publish<OrderCreatedPayload>('order.created', {
    orderId: 'ord-001',
    total: 42.5,
  });
  console.log(
    'published order.created (' +
      result.eventId +
      '): delivered ' +
      result.delivered +
      ', failed ' +
      result.failed,
  );
  console.log('audit log entries: ' + context.auditLog.length);
}

if (require.main === module) {
  void main();
}
