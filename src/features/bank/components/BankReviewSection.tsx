"use client";

import { useId, useState } from "react";
import { EyeOff, ReceiptText } from "lucide-react";
import { Button } from "@/components/ui/Button";
import { SelectMenu, type SelectMenuOption } from "@/components/ui/SelectMenu";
import { Surface } from "@/components/ui/Surface";
import { bankEventLocalDate, signedBankEventAmount, type BankEvent } from "@/domain/bank-events";
import { formatCurrency } from "@/domain/calendar";
import type { AppLanguage } from "@/domain/types";
import { formatSignedCurrency } from "@/features/plan/lib/insight-format";
import { formatShortDate } from "@/features/plan/lib/plan-dashboard";
import { formatMessage, t } from "@/shared/i18n";
import { bankEventTitle } from "../lib/bank-event-labels";

// Una cuenta sin elegir en el menú de asignar.
const NO_ACCOUNT = "";

// "Por revisar (N)": movimientos del banco que no se han podido asignar solos.
// Cada uno se apunta en una cuenta, se paga como un recibo o se ignora.
export function BankReviewSection({
  events,
  accountOptions,
  language,
  timeZone,
  busyIds,
  onAssign,
  onBill,
  onIgnore,
}: {
  events: BankEvent[];
  accountOptions: Array<SelectMenuOption<string>>;
  language: AppLanguage;
  timeZone: string;
  // Movimientos con un cambio en curso.
  busyIds: ReadonlySet<string>;
  onAssign: (event: BankEvent, accountId: string) => void;
  onBill: (event: BankEvent) => void;
  onIgnore: (event: BankEvent) => void;
}) {
  const titleId = useId();
  if (!events.length) return null;

  return (
    <Surface
      as="section"
      variant="muted"
      padding="sm"
      aria-labelledby={titleId}
      className="mt-4 grid min-w-0 gap-2"
    >
      <header className="min-w-0">
        <h3 id={titleId} className="text-base font-semibold text-[var(--app-text)]">
          {formatMessage("bank.review.title", { count: events.length }, language)}
        </h3>
        <p className="mt-0.5 text-xs text-[var(--app-text-muted)]">
          {t("bank.review.subtitle", language)}
        </p>
      </header>
      <ul className="grid gap-2">
        {events.map((event) => (
          <li key={event.id} className="min-w-0">
            <BankReviewItem
              event={event}
              accountOptions={accountOptions}
              language={language}
              timeZone={timeZone}
              busy={busyIds.has(event.id)}
              onAssign={(accountId) => onAssign(event, accountId)}
              onBill={() => onBill(event)}
              onIgnore={() => onIgnore(event)}
            />
          </li>
        ))}
      </ul>
    </Surface>
  );
}

function BankReviewItem({
  event,
  accountOptions,
  language,
  timeZone,
  busy,
  onAssign,
  onBill,
  onIgnore,
}: {
  event: BankEvent;
  accountOptions: Array<SelectMenuOption<string>>;
  language: AppLanguage;
  timeZone: string;
  busy: boolean;
  onAssign: (accountId: string) => void;
  onBill: () => void;
  onIgnore: () => void;
}) {
  const [menuOpen, setMenuOpen] = useState(false);
  const title = bankEventTitle(event, language);
  const selected = accountOptions.find((option) => option.value === event.accountId);

  return (
    <article
      aria-label={title}
      className="app-list-item grid min-w-0 gap-2 rounded-[var(--app-radius-md)] px-3 py-2"
    >
      <div className="flex flex-wrap items-start justify-between gap-x-3">
        <div className="min-w-0 flex-1 basis-40">
          <p className="text-xs text-[var(--app-text-muted)]">
            {formatShortDate(bankEventLocalDate(event, timeZone), language)}
          </p>
          <p className="break-words text-sm font-semibold text-[var(--app-text)]">{title}</p>
        </div>
        <p className="app-money shrink-0 text-sm font-semibold text-[var(--app-text)]">
          {formatSignedCurrency(signedBankEventAmount(event), formatCurrency)}
        </p>
      </div>
      <div className="flex flex-wrap items-center gap-2" aria-busy={busy || undefined}>
        {accountOptions.length ? (
          <div className="min-w-0 flex-1 basis-40">
            <SelectMenu
              open={menuOpen && !busy}
              onOpenChange={setMenuOpen}
              value={selected?.value ?? NO_ACCOUNT}
              label={`${t("bank.review.account", language)}: ${
                selected?.label ?? t("bank.review.chooseAccount", language)
              }`}
              options={accountOptions}
              onChange={(accountId) => {
                if (accountId) onAssign(accountId);
              }}
              align="left"
              keepOrder
            />
          </div>
        ) : null}
        {event.direction === "out" ? (
          <Button
            size="sm"
            variant="soft"
            disabled={busy}
            leadingIcon={<ReceiptText size={16} aria-hidden="true" />}
            onClick={onBill}
          >
            {t("bank.review.isBill", language)}
          </Button>
        ) : null}
        <Button
          size="sm"
          variant="ghost"
          disabled={busy}
          leadingIcon={<EyeOff size={16} aria-hidden="true" />}
          onClick={onIgnore}
        >
          {t("bank.review.ignore", language)}
        </Button>
      </div>
    </article>
  );
}
