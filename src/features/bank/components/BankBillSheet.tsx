"use client";

import { Button } from "@/components/ui/Button";
import { Sheet } from "@/components/ui/Sheet";
import type { BankEvent } from "@/domain/bank-events";
import { formatCurrency } from "@/domain/calendar";
import type { AppLanguage, ExpenseOccurrence } from "@/domain/types";
import { PlanSheetHeader } from "@/features/plan/components/PlanSheetHeader";
import { formatShortDate } from "@/features/plan/lib/plan-dashboard";
import { t } from "@/shared/i18n";
import { bankEventSummary } from "../lib/bank-event-labels";

// "Es un recibo": elegir qué recibo pendiente pagó este movimiento. Se paga
// con el importe del banco.
export function BankBillSheet({
  event,
  occurrences,
  language,
  onPick,
  onClose,
}: {
  event: BankEvent;
  // Recibos pendientes, el más parecido primero.
  occurrences: ExpenseOccurrence[];
  language: AppLanguage;
  onPick: (occurrence: ExpenseOccurrence) => void;
  onClose: () => void;
}) {
  return (
    <Sheet ariaLabelledBy="bank-bill-title" onBackdropClick={onClose} contentClassName="sm:max-w-sm">
      <div className="p-5">
        <PlanSheetHeader
          title={t("bank.review.billTitle", language)}
          titleId="bank-bill-title"
          subtitle={bankEventSummary(event, language)}
          capitalizeSubtitle={false}
          onClose={onClose}
          language={language}
        />
        {occurrences.length ? (
          <ul className="mt-5 grid gap-2">
            {occurrences.map((occurrence) => (
              <li key={occurrence.id}>
                <Button
                  variant="secondary"
                  className="h-auto min-h-11 w-full justify-between gap-3 py-2 text-left"
                  onClick={() => onPick(occurrence)}
                >
                  <span className="min-w-0 break-words">
                    {occurrence.template.name}
                    <span className="block text-xs font-medium text-[var(--app-text-muted)]">
                      {formatShortDate(occurrence.estimatedChargeDate, language)}
                    </span>
                  </span>
                  <span className="app-money shrink-0">
                    {formatCurrency(occurrence.template.amount)}
                  </span>
                </Button>
              </li>
            ))}
          </ul>
        ) : (
          <p className="mt-5 text-sm text-[var(--app-text-muted)]">
            {t("bank.review.billEmpty", language)}
          </p>
        )}
      </div>
    </Sheet>
  );
}
