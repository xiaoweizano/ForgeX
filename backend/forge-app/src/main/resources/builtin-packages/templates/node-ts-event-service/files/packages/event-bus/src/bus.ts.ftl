import { randomUUID } from 'node:crypto';

/** Envelope carried on the bus for every published domain event. */
export interface EventEnvelope<T = unknown> {
  id: string;
  type: string;
  occurredAt: string;
  payload: T;
}

export type EventHandler<T = unknown> = (event: EventEnvelope<T>) => Promise<void> | void;

export interface DeadLetter {
  event: EventEnvelope<unknown>;
  handler: string;
  error: string;
}

export interface PublishResult {
  eventId: string;
  delivered: number;
  failed: number;
}

interface Subscription {
  name: string;
  handler: EventHandler<unknown>;
}

/**
 * In-process typed event bus: handlers subscribe by event type, publish delivers to every
 * subscriber, and a failing handler never blocks the others — its failure is recorded as a dead
 * letter instead.
 */
export class EventBus {
  private readonly subscribers = new Map<string, Subscription[]>();
  private readonly deadLetters: DeadLetter[] = [];

  subscribe<T>(type: string, name: string, handler: EventHandler<T>): () => void {
    const subscriptions = this.subscribers.get(type) ?? [];
    const subscription: Subscription = { name, handler: handler as EventHandler<unknown> };
    subscriptions.push(subscription);
    this.subscribers.set(type, subscriptions);
    return () => {
      const current = this.subscribers.get(type) ?? [];
      this.subscribers.set(
        type,
        current.filter((entry) => entry !== subscription),
      );
    };
  }

  async publish<T>(type: string, payload: T): Promise<PublishResult> {
    const event: EventEnvelope<T> = {
      id: randomUUID(),
      type,
      occurredAt: new Date().toISOString(),
      payload,
    };
    let delivered = 0;
    let failed = 0;
    for (const subscription of [...(this.subscribers.get(type) ?? [])]) {
      try {
        await subscription.handler(event);
        delivered += 1;
      } catch (error) {
        failed += 1;
        this.deadLetters.push({
          event: event as EventEnvelope<unknown>,
          handler: subscription.name,
          error: error instanceof Error ? error.message : String(error),
        });
      }
    }
    return { eventId: event.id, delivered, failed };
  }

  deadLetterCount(): number {
    return this.deadLetters.length;
  }

  deadLettersSnapshot(): readonly DeadLetter[] {
    return [...this.deadLetters];
  }
}
