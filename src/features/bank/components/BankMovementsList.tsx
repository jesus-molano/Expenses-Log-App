import { bankEventLocalDate, signedBankEventAmount, type BankEvent } from "@/domain/bank-events";
import { formatCurrency } from "@/domain/calendar";
import type { AppLanguage } from "@/domain/types";
import { formatSignedCurrency } from "@/features/plan/lib/insight-format";
import { formatShortDate } from "@/features/plan/lib/plan-dashboard";
import { cn } from "@/shared/ui";
import {
  bankEventStatusChipClass,
  bankEventStatusLabel,
  bankEventTitle,
} from "../lib/bank-event-labels";

// Movimientos del banco de una cuenta: fecha, qué fue, importe con signo y en
// qué estado está.
export function BankMovementsList({
  id,
  label,
  events,
  language,
  timeZone,
}: {
  id?: string;
  label: string;
  events: BankEvent[];
  language: AppLanguage;
  timeZone: string;
}) {
  return (
    <ul id={id} aria-label={label} className="grid gap-1">
      {events.map((event) => (
        <li
          key={event.id}
          className="flex min-h-11 flex-wrap items-center justify-between gap-x-3 gap-y-1 rounded-[var(--app-radius-sm)] px-1 py-1"
        >
          <span className="min-w-0 flex-1 basis-40">
            <span className="block text-xs text-[var(--app-text-muted)]">
              {formatShortDate(bankEventLocalDate(event, timeZone), language)}
            </span>
            <span
              className={cn(
                "block break-words text-sm text-[var(--app-text)]",
                event.status === "ignored" && "line-through text-[var(--app-text-muted)]",
              )}
            >
              {bankEventTitle(event, language)}
            </span>
          </span>
          <span className="flex shrink-0 items-center gap-2">
            <span
              className={cn(
                "app-money text-sm font-semibold",
                event.direction === "in" ? "text-[var(--app-success)]" : "text-[var(--app-text)]",
              )}
            >
              {formatSignedCurrency(signedBankEventAmount(event), formatCurrency)}
            </span>
            <span
              className={cn(
                "app-chip px-2 py-0.5 text-xs font-semibold",
                bankEventStatusChipClass(event.status),
              )}
            >
              {bankEventStatusLabel(event.status, language)}
            </span>
          </span>
        </li>
      ))}
    </ul>
  );
}
