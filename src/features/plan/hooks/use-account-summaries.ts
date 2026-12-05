"use client";

import { useMemo } from "react";
import type { BankEvent } from "@/domain/bank-events";
import { periodRange, type BudgetCycle } from "@/domain/budget-cycle";
import { getMonthlySavingsTarget } from "@/domain/finance";
import { resolveReminderPreferences } from "@/domain/reminder-schedule";
import type { AppLanguage, ExpenseStore } from "@/domain/types";
import {
  billsCoverage,
  pendingInBudgetMonth,
  summarizeAccounts,
} from "../lib/account-summary";

// Cuentas con sus saldos (estimados con los movimientos del banco) y lo que
// se compara con ellos en el mes activo: lo que queda por pagar (cuentas de
// recibos) y el objetivo de ahorro. Los días de los movimientos se cuentan en
// la zona de los avisos, como en el servidor.
export function useAccountSummaries({
  store,
  activeMonthId,
  cycle,
  language,
  bankEvents = NO_EVENTS,
}: {
  store: ExpenseStore;
  activeMonthId: string;
  cycle: BudgetCycle;
  language: AppLanguage;
  bankEvents?: BankEvent[];
}) {
  return useMemo(() => {
    const timeZone = resolveReminderPreferences(store).timeZone;
    const summaries = summarizeAccounts(store.finance, bankEvents, timeZone);
    const hasBills = summaries.some((summary) => summary.account.role === "bills");
    const coverage = hasBills
      ? billsCoverage(summaries, {
          pending: pendingInBudgetMonth(store, activeMonthId, cycle, language),
          monthStart: periodRange(activeMonthId, cycle).start,
        })
      : null;
    return {
      summaries,
      coverage,
      timeZone,
      savingsTarget: getMonthlySavingsTarget(store.finance, activeMonthId),
    };
  }, [activeMonthId, bankEvents, cycle, language, store]);
}

const NO_EVENTS: BankEvent[] = [];
