import {
  balanceCheckinsOf,
  listBalanceAccounts,
  type BalanceAccountView,
} from "@/domain/balance-accounts";
import {
  bankEventsSince,
  estimateAccountBalance,
  resolveBankEventAccount,
  type AccountBalanceEstimate,
  type BalanceCheckpoint,
  type BankEvent,
} from "@/domain/bank-events";
import { periodRange, type BudgetCycle } from "@/domain/budget-cycle";
import { APP_TIME_ZONE } from "@/domain/calendar";
import { occurrencesDueBetween } from "@/domain/finance";
import { monthPendingSummary } from "@/domain/pending";
import type { AppLanguage, ExpenseStore, FinanceStore } from "@/domain/types";
import {
  activeBalanceEntries,
  balanceTrend,
  type BalanceEntry,
  type BalanceTrend,
} from "./balance-log";

export type AccountSummary = {
  account: BalanceAccountView;
  entries: BalanceEntry[];
  trend: BalanceTrend | null;
  // Saldo estimado con los movimientos del banco; null sin movimientos o sin
  // un saldo del que partir.
  estimate: AccountBalanceEstimate | null;
  // Movimientos del banco desde el último saldo anotado (todos, del más
  // reciente al más antiguo).
  recentEvents: BankEvent[];
};

// Cada cuenta que se muestra con sus saldos, el último frente al anterior y,
// con movimientos del banco, su saldo estimado. `timeZone` es la de los
// avisos del usuario: la misma en la app y en el servidor.
export function summarizeAccounts(
  finance: FinanceStore,
  bankEvents: BankEvent[] = [],
  timeZone: string = APP_TIME_ZONE,
): AccountSummary[] {
  const accounts = listBalanceAccounts(finance);
  const eventsByAccount = groupBankEventsByAccount(bankEvents, accounts);
  return accounts.map((account) => {
    const entries = activeBalanceEntries(finance, account.id);
    const events = eventsByAccount.get(account.id) ?? [];
    const checkins = balanceCheckpoints(finance, account.id, entries);
    return {
      account,
      entries,
      trend: balanceTrend(entries),
      estimate: events.length ? estimateAccountBalance({ checkins, events, timeZone }) : null,
      recentEvents: bankEventsSince(events, checkins.at(-1) ?? null, timeZone),
    };
  });
}

// Los saldos anotados con el momento en que se anotaron: un saldo anotado hoy
// no incluye lo que se gasta después.
function balanceCheckpoints(
  finance: FinanceStore,
  accountId: string,
  entries: BalanceEntry[],
): BalanceCheckpoint[] {
  const checkins = balanceCheckinsOf(finance, accountId);
  return entries.map((entry) => ({ ...entry, recordedAt: checkins[entry.date]?.updatedAt }));
}

// Movimientos de cada cuenta. Los que no se pueden asignar a ninguna no están.
export function groupBankEventsByAccount(
  events: BankEvent[],
  accounts: BalanceAccountView[],
): Map<string, BankEvent[]> {
  const byAccount = new Map<string, BankEvent[]>();
  for (const event of events) {
    const accountId = resolveBankEventAccount(event, accounts);
    if (!accountId) continue;
    byAccount.set(accountId, [...(byAccount.get(accountId) ?? []), event]);
  }
  return byAccount;
}

export type CurrentBalance = { amount: number; date: string; estimated: boolean };

// Lo que tiene ahora la cuenta: el saldo estimado si hubo movimientos después
// del último saldo anotado y, si no, ese saldo.
export function currentBalance(summary: AccountSummary): CurrentBalance | null {
  if (summary.estimate?.estimated) {
    return { amount: summary.estimate.amount, date: summary.estimate.asOf, estimated: true };
  }
  if (summary.trend) {
    return { amount: summary.trend.latest.amount, date: summary.trend.latest.date, estimated: false };
  }
  return null;
}

// Lo que queda por pagar en un mes de presupuesto: la regla única de "Por
// pagar" (`monthPendingSummary`) sobre los cobros de sus días, la misma que
// la cabecera de Gastos y el plan del mes. `settledIds`: recibos que un cargo
// del banco ya pagó aunque la app aún no los haya marcado.
export function pendingInBudgetMonth(
  store: ExpenseStore,
  monthId: string,
  cycle: BudgetCycle,
  language: AppLanguage,
  settledIds?: ReadonlySet<string>,
) {
  const range = periodRange(monthId, cycle);
  const summary = monthPendingSummary(
    occurrencesDueBetween(store, range.start, range.end, language),
    monthId,
    range,
  );
  if (!settledIds?.size) return summary.total;
  return cents(
    summary.items
      .filter((occurrence) => !settledIds.has(occurrence.id))
      .reduce((sum, occurrence) => sum + occurrence.template.amount, 0),
  );
}

export type BillsCoverage = {
  // Cuentas de recibos y, de ellas, las que tienen algún saldo (las que se
  // suman).
  accountCount: number;
  countedCount: number;
  balance: number;
  pending: number;
  // Saldo menos lo que queda por pagar: negativo si no llega.
  leftover: number;
  // Fecha del saldo más antiguo de los sumados.
  balanceDate: string | null;
  // Ese saldo es de antes de que empezara el mes activo: puede no estar al día.
  stale: boolean;
  // Alguna cuenta suma su saldo estimado con los movimientos del banco.
  estimated: boolean;
};

// Saldo de las cuentas de recibos frente a lo que queda por pagar en el mes
// activo. Con varias cuentas de recibos se suma el saldo actual de cada una
// (el estimado si hubo movimientos del banco después del último anotado).
// null si no hay ninguna cuenta de recibos.
export function billsCoverage(
  summaries: AccountSummary[],
  { pending, monthStart }: { pending: number; monthStart: string },
): BillsCoverage | null {
  const bills = summaries.filter((summary) => summary.account.role === "bills");
  if (!bills.length) return null;
  const latest = bills.flatMap((summary) => {
    const balance = currentBalance(summary);
    return balance ? [balance] : [];
  });
  const balance = cents(latest.reduce((sum, entry) => sum + entry.amount, 0));
  const balanceDate = latest.length
    ? latest.map((entry) => entry.date).sort()[0]
    : null;

  return {
    accountCount: bills.length,
    countedCount: latest.length,
    balance,
    pending: cents(pending),
    leftover: cents(balance - pending),
    balanceDate,
    stale: balanceDate !== null && balanceDate < monthStart,
    estimated: latest.some((balance) => balance.estimated),
  };
}

export type AccountInsight = {
  // Cambio desde el saldo anterior (ahorro y libre, si hay dos saldos).
  change: BalanceTrend | null;
  // Objetivo de ahorro del mes activo (solo cuentas de ahorro).
  savingsTarget: number | null;
};

// Lo que enseña cada cuenta según su papel. Las de recibos se comparan juntas
// con lo pendiente (`billsCoverage`).
export function accountInsight(
  summary: AccountSummary,
  { savingsTarget }: { savingsTarget: number },
): AccountInsight {
  const change = summary.trend?.previous ? summary.trend : null;
  switch (summary.account.role) {
    case "bills":
      return { change: null, savingsTarget: null };
    case "savings":
      return { change, savingsTarget };
    case "spending":
      return { change, savingsTarget: null };
  }
}

function cents(value: number) {
  return Math.round(value * 100) / 100;
}
