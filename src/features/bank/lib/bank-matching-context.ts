import { bankEventLocalDate, type BankEvent } from "@/domain/bank-events";
import { matchableOccurrences, matchBankEventToOccurrence } from "@/domain/bank-matching";
import { zonedDateParts } from "@/domain/calendar";
import { resolveReminderPreferences } from "@/domain/reminder-schedule";
import type { ExpenseOccurrence, ExpenseStore } from "@/domain/types";

// Contexto que usan la app y el servidor para casar movimientos con recibos:
// zona y día del usuario, y lo que se puede pagar este mes.
export function bankMatchingContext(store: ExpenseStore, now: Date) {
  const timeZone = resolveReminderPreferences(store).timeZone;
  const language = store.preferences?.language ?? "es";
  const today = zonedDateParts(now, timeZone).date;
  return {
    timeZone,
    language,
    today,
    occurrences: matchableOccurrences(store, today, language),
  };
}

export function matchEventToBill(
  event: BankEvent,
  occurrences: ExpenseOccurrence[],
  timeZone: string,
) {
  return matchBankEventToOccurrence(
    { ...event, occurredOn: bankEventLocalDate(event, timeZone) },
    occurrences,
  );
}
