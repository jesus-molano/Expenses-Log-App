import type { BankEvent } from "@/domain/bank-events";
import type { ExpenseOccurrence } from "@/domain/types";

// Movimientos por revisar, del más reciente al más antiguo.
export function eventsToReview(events: BankEvent[]) {
  return events
    .filter((event) => event.status === "needs_review")
    .sort((a, b) => b.occurredAt.localeCompare(a.occurredAt));
}

// Recibos que puede haber pagado un movimiento: primero los de importe más
// parecido y, a igualdad, los que se cargan antes.
export function billOptionsFor(event: Pick<BankEvent, "amount">, occurrences: ExpenseOccurrence[]) {
  return [...occurrences].sort(
    (a, b) =>
      Math.abs(a.template.amount - event.amount) - Math.abs(b.template.amount - event.amount) ||
      a.estimatedChargeDate.localeCompare(b.estimatedChargeDate),
  );
}
