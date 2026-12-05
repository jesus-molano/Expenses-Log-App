"use client";

import { useMemo, useState } from "react";
import { listBalanceAccounts } from "@/domain/balance-accounts";
import { resolveBankEventAccount, type BankEvent } from "@/domain/bank-events";
import { formatCurrency } from "@/domain/calendar";
import type { AppLanguage, ExpenseOccurrence, ExpenseStore } from "@/domain/types";
import type { ActionToastState } from "@/features/expenses/hooks/use-action-toast";
import { accountDisplayName } from "@/features/plan/lib/account-labels";
import { formatMessage, t } from "@/shared/i18n";
import type { BankEventsController } from "./use-bank-events-controller";
import { bankMatchingContext } from "../lib/bank-matching-context";
import { billOptionsFor, eventsToReview } from "../lib/bank-review";

type Toast = Omit<ActionToastState, "id">;

// "Por revisar" de Cuentas: apuntar un movimiento en una cuenta, pagar con él
// un recibo o ignorarlo, con su aviso (y "Deshacer" donde se puede).
export function useBankReview({
  store,
  bank,
  language,
  now,
  showToast,
  dismissToast,
}: {
  store: ExpenseStore;
  bank: Pick<
    BankEventsController,
    "events" | "assignEvent" | "ignoreEvent" | "restoreEvent" | "payBillWithEvent" | "undoBillPayment"
  >;
  language: AppLanguage;
  now: Date;
  showToast: (toast: Toast) => void;
  dismissToast: () => void;
}) {
  const [busyIds, setBusyIds] = useState<ReadonlySet<string>>(new Set());
  const [billEvent, setBillEvent] = useState<BankEvent | null>(null);
  const accounts = useMemo(() => listBalanceAccounts(store.finance), [store.finance]);
  const events = useMemo(() => eventsToReview(bank.events), [bank.events]);
  const billOptions = useMemo(
    () => (billEvent ? billOptionsFor(billEvent, bankMatchingContext(store, now).occurrences) : []),
    [billEvent, now, store],
  );

  function setBusy(id: string, busy: boolean) {
    setBusyIds((current) => {
      const next = new Set(current);
      if (busy) next.add(id);
      else next.delete(id);
      return next;
    });
  }

  async function run(
    event: BankEvent,
    action: () => Promise<BankEvent | null>,
    onDone: () => void,
  ) {
    setBusy(event.id, true);
    try {
      if (await action()) onDone();
    } catch {
      showToast({ message: t("bank.review.error", language) });
    } finally {
      setBusy(event.id, false);
    }
  }

  function undo(action: () => Promise<unknown>): Pick<Toast, "actionLabel" | "onAction"> {
    return {
      actionLabel: t("common.undo", language),
      onAction: () => {
        dismissToast();
        void action().catch(() => showToast({ message: t("bank.review.error", language) }));
      },
    };
  }

  function assign(event: BankEvent, accountId: string) {
    const account = accounts.find((item) => item.id === accountId);
    if (!account) return;
    void run(
      event,
      () => bank.assignEvent(event, accountId),
      () =>
        showToast({
          message: formatMessage(
            "bank.review.assigned",
            { account: accountDisplayName(account, language) },
            language,
          ),
          ...undo(() => bank.restoreEvent(event, "needs_review")),
        }),
    );
  }

  function ignore(event: BankEvent) {
    void run(
      event,
      () => bank.ignoreEvent(event),
      () =>
        showToast({
          message: t("bank.review.ignored", language),
          ...undo(() => bank.restoreEvent(event, "needs_review")),
        }),
    );
  }

  function pickBill(occurrence: ExpenseOccurrence) {
    const event = billEvent;
    setBillEvent(null);
    if (!event) return;
    void run(
      event,
      () => bank.payBillWithEvent(event, occurrence, resolveBankEventAccount(event, accounts)),
      () =>
        showToast({
          message: formatMessage(
            "bank.review.billPaid",
            { name: occurrence.template.name, amount: formatCurrency(event.amount) },
            language,
          ),
          ...undo(() => bank.undoBillPayment(event, occurrence)),
        }),
    );
  }

  return {
    events,
    busyIds,
    accountOptions: accounts.map((account) => ({
      value: account.id,
      label: accountDisplayName(account, language),
    })),
    billEvent,
    billOptions,
    assign,
    ignore,
    openBill: setBillEvent,
    closeBill: () => setBillEvent(null),
    pickBill,
  };
}
