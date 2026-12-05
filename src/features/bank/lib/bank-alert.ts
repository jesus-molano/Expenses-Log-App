import { listBalanceAccounts } from "@/domain/balance-accounts";
import {
  bankEventLocalDate,
  resolveBankEventAccount,
  type BankEvent,
} from "@/domain/bank-events";
import { matchableOccurrences, matchBankEventToOccurrence } from "@/domain/bank-matching";
import { periodRange } from "@/domain/budget-cycle";
import { activeBudgetMonth } from "@/domain/budget-month";
import { formatCurrency, zonedDateParts } from "@/domain/calendar";
import { resolveReminderPreferences } from "@/domain/reminder-schedule";
import type { AppLanguage, ExpenseOccurrence, ExpenseStore } from "@/domain/types";
import { billsAccountLabel } from "@/features/plan/lib/accounts-headline";
import {
  billsCoverage,
  currentBalance,
  pendingInBudgetMonth,
  summarizeAccounts,
} from "@/features/plan/lib/account-summary";
import type { PushNotificationPayload } from "@/pwa/push-payload";
import { formatMessage } from "@/shared/i18n";
import { bankEventSummary } from "./bank-event-labels";

// Un aviso dura poco: pasadas unas horas el saldo ya habrá cambiado.
export const BANK_ALERT_TTL_SECONDS = 6 * 60 * 60;
export const BANK_ALERT_KIND = "bank_alert";

export type BankAlert = {
  language: AppLanguage;
  // Cuenta de recibos ("Sabadell") o "Recibos" si se suman varias.
  accountLabel: string;
  balance: number;
  pending: number;
  // Saldo menos lo que queda por pagar.
  leftover: number;
};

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

// Si el movimiento recién guardado deja a la cuenta de recibos sin llegar a
// lo que queda por pagar este mes (con el margen elegido), los datos del
// aviso; si no, null. Solo cargos (no ingresos) de una cuenta de recibos que
// no sean un recibo esperado: ese ya estaba en lo pendiente. `events` son
// los movimientos recientes del usuario, el nuevo incluido.
export function evaluateBankAlert({
  store,
  event,
  events,
  threshold,
  now,
}: {
  store: ExpenseStore;
  event: BankEvent;
  events: BankEvent[];
  threshold: number;
  now: Date;
}): BankAlert | null {
  if (event.direction !== "out" || event.status === "ignored") return null;
  const accounts = listBalanceAccounts(store.finance);
  const accountId = resolveBankEventAccount(event, accounts);
  const account = accounts.find((item) => item.id === accountId);
  if (!account || account.role !== "bills") return null;

  const { timeZone, language, today, occurrences } = bankMatchingContext(store, now);
  if (matchEventToBill(event, occurrences, timeZone)) return null;

  // Recibos que otro cargo aún sin aplicar en la app ya pagó: su dinero ya
  // salió del saldo estimado y no deben contar también como pendientes.
  const settled = new Set(
    events.flatMap((other) => {
      if (other.id === event.id || other.status !== "new") return [];
      const match = matchEventToBill(other, occurrences, timeZone);
      return match ? [match.id] : [];
    }),
  );
  const { monthId, cycle } = activeBudgetMonth(store.finance, today);
  const summaries = summarizeAccounts(store.finance, withEvent(events, event), timeZone);
  const own = summaries.find((summary) => summary.account.id === account.id);
  if (!own || !currentBalance(own)) return null;
  const coverage = billsCoverage(summaries, {
    pending: pendingInBudgetMonth(store, monthId, cycle, language, settled),
    monthStart: periodRange(monthId, cycle).start,
  });
  if (!coverage || coverage.leftover >= threshold) return null;

  return {
    language,
    accountLabel: billsAccountLabel(summaries, language),
    balance: coverage.balance,
    pending: coverage.pending,
    leftover: coverage.leftover,
  };
}

// "Compra 12,00 € · MERCADONA" / "Sabadell: te quedan unos 198,00 € y faltan
// 200,00 € de recibos (te faltan 2,00 €)". Abre Cuentas.
export function buildBankAlertPayload(alert: BankAlert, event: BankEvent): PushNotificationPayload {
  const { language } = alert;
  return {
    title: bankEventSummary(event, language),
    body: formatMessage(
      alert.leftover < 0 ? "bank.alert.bodyShort" : "bank.alert.bodyTight",
      {
        account: alert.accountLabel,
        balance: formatCurrency(alert.balance),
        pending: formatCurrency(alert.pending),
        amount: formatCurrency(Math.abs(alert.leftover)),
      },
      language,
    ),
    url: "/accounts",
    tag: `${BANK_ALERT_KIND}:${event.id}`,
    lang: language,
  };
}

function withEvent(events: BankEvent[], event: BankEvent) {
  return events.some((item) => item.id === event.id) ? events : [...events, event];
}
