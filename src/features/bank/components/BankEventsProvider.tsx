"use client";

import { createContext, useContext } from "react";
import { ActionToast } from "@/components/ui/ActionToast";
import { formatCurrency } from "@/domain/calendar";
import { useActionToast } from "@/features/expenses/hooks/use-action-toast";
import { formatMessage, t } from "@/shared/i18n";
import { useExpenseStore } from "@/stores/app/use-expense-store";
import {
  useBankEventsController,
  type BankEventsController,
} from "../hooks/use-bank-events-controller";

const BankEventsContext = createContext<BankEventsController | null>(null);

const NO_BANK_EVENTS: BankEventsController = {
  events: [],
  availability: "unknown",
  refreshing: false,
  refresh: async () => undefined,
  assignEvent: async () => null,
  ignoreEvent: async () => null,
  restoreEvent: async () => null,
  payBillWithEvent: async () => null,
  undoBillPayment: async () => null,
};

// Movimientos del banco en cualquier pantalla: los recibos que se pagan solos
// con una notificación avisan aquí, con "Deshacer", estés donde estés.
export function BankEventsProvider({ children }: { children: React.ReactNode }) {
  const { store, syncStatus, payOccurrence, togglePaid } = useExpenseStore();
  const toast = useActionToast();
  const language = store.preferences?.language ?? "es";
  const controller = useBankEventsController({
    store,
    syncStatus,
    payOccurrence,
    togglePaid,
    onAutoPaid: ({ event, occurrence }) =>
      toast.show({
        message: formatMessage(
          "bank.paidToast",
          { name: occurrence.template.name, amount: formatCurrency(event.amount) },
          language,
        ),
        actionLabel: t("common.undo", language),
        onAction: () => {
          void controller.undoBillPayment(event, occurrence).catch(() => undefined);
          toast.dismiss();
        },
      }),
  });

  return (
    <BankEventsContext.Provider value={controller}>
      {children}
      {toast.toast ? (
        <ActionToast
          key={toast.toast.id}
          message={toast.toast.message}
          actionLabel={toast.toast.actionLabel}
          onAction={toast.toast.onAction}
          onPause={toast.pause}
          onResume={toast.resume}
        />
      ) : null}
    </BankEventsContext.Provider>
  );
}

// Sin el provider (tests de pantallas sueltas) no hay movimientos.
export function useBankEvents(): BankEventsController {
  return useContext(BankEventsContext) ?? NO_BANK_EVENTS;
}
