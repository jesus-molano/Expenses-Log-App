import { listBalanceAccounts } from "@/domain/balance-accounts";
import { resolveBankEventAccount, type BankEvent } from "@/domain/bank-events";
import type { ExpenseOccurrence, ExpenseStore } from "@/domain/types";
import { bankMatchingContext, matchEventToBill } from "./bank-matching-context";

// Qué hacer con cada movimiento nuevo:
// - "pay": es un recibo pendiente; se paga con el importe real y queda
//   aplicado.
// - "apply": solo cuenta para el saldo de su cuenta.
// - "review": no hay cuenta a la que apuntarlo; queda por revisar.
export type BankEventAction =
  | { type: "pay"; event: BankEvent; occurrence: ExpenseOccurrence; accountId: string | null }
  | { type: "apply"; event: BankEvent; accountId: string }
  | { type: "review"; event: BankEvent };

// Plan para los movimientos en estado "new" (los demás ya se decidieron, aquí
// o en otro dispositivo). Un recibo solo lo paga un movimiento: dos cargos
// iguales no pagan dos veces el mismo. Lo ya pagado no vuelve a casar, así
// que repetir el plan tras sincronizar no paga de nuevo.
export function planBankEventApplication(
  events: BankEvent[],
  store: ExpenseStore,
  now: Date,
): BankEventAction[] {
  const pending = events
    .filter((event) => event.status === "new")
    .sort((a, b) => a.occurredAt.localeCompare(b.occurredAt));
  if (!pending.length) return [];

  const accounts = listBalanceAccounts(store.finance);
  const { timeZone, occurrences } = bankMatchingContext(store, now);
  let available = occurrences;

  return pending.map((event): BankEventAction => {
    const accountId = resolveBankEventAccount(event, accounts);
    const match = matchEventToBill(event, available, timeZone);
    if (match) {
      available = available.filter((occurrence) => occurrence.id !== match.id);
      return { type: "pay", event, occurrence: match, accountId };
    }
    return accountId ? { type: "apply", event, accountId } : { type: "review", event };
  });
}
