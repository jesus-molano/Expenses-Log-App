"use client";

import { useId, useState } from "react";
import { ChevronDown, ChevronUp, Pencil, Plus } from "lucide-react";
import { Button } from "@/components/ui/Button";
import { IconButton } from "@/components/ui/IconButton";
import { Surface } from "@/components/ui/Surface";
import { formatCurrency } from "@/domain/calendar";
import type { AppLanguage } from "@/domain/types";
import { formatMonthName } from "@/features/expenses/lib/month-view";
import { BankMovementsList } from "@/features/bank/components/BankMovementsList";
import { formatMessage, t } from "@/shared/i18n";
import { cn } from "@/shared/ui";
import {
  accountDisplayName,
  accountRoleChipClass,
  accountRoleLabel,
} from "../lib/account-labels";
import {
  currentBalance,
  type AccountInsight,
  type AccountSummary,
} from "../lib/account-summary";
import type { BalanceEntry } from "../lib/balance-log";
import { formatShortDate } from "../lib/plan-dashboard";
import { useMoveFocus } from "../hooks/use-move-focus";
import { BalanceHistory, BalanceTrendLine } from "./BalanceHistory";

// Una cuenta: su saldo (estimado si el banco ha avisado de movimientos
// después del último anotado), lo que toca según su papel, los movimientos
// desde entonces y su historial.
export function AccountCard({
  summary,
  insight,
  monthId,
  language,
  timeZone,
  position,
  canMoveUp,
  canMoveDown,
  showReorder,
  onRecord,
  onEdit,
  onMove,
  onDeleteEntry,
}: {
  summary: AccountSummary;
  insight: AccountInsight;
  // Mes activo, para el objetivo de ahorro.
  monthId: string;
  language: AppLanguage;
  // Zona de los avisos: el día de cada movimiento.
  timeZone: string;
  // Puesto en la lista: al cambiar tras subirla o bajarla, el foco vuelve a
  // sus botones.
  position: number;
  canMoveUp: boolean;
  canMoveDown: boolean;
  showReorder: boolean;
  onRecord: () => void;
  onEdit: () => void;
  onMove: (direction: -1 | 1) => void;
  onDeleteEntry: (entry: BalanceEntry) => void;
}) {
  const titleId = useId();
  const historyId = useId();
  const movementsId = useId();
  const [historyOpen, setHistoryOpen] = useState(false);
  const [movementsOpen, setMovementsOpen] = useState(false);
  const { upRef, downRef, move } = useMoveFocus({ position, canMoveUp, canMoveDown, onMove });
  const { account, entries, trend, estimate, recentEvents } = summary;
  const balance = currentBalance(summary);
  const name = accountDisplayName(account, language);
  const label = (key: "insights.accounts.moveUp" | "insights.accounts.moveDown" | "insights.accounts.edit") =>
    formatMessage(key, { name }, language);

  return (
    <Surface
      as="article"
      variant="muted"
      padding="sm"
      aria-labelledby={titleId}
      className="grid min-w-0 gap-3"
    >
      <header className="flex min-w-0 items-start gap-2">
        <div className="min-w-0 flex-1 pt-1">
          <h3
            id={titleId}
            className="break-words text-base font-semibold leading-snug text-[var(--app-text)]"
          >
            {name}
          </h3>
          <span
            className={cn(
              "app-chip mt-1 inline-flex px-2 py-0.5 text-xs font-semibold",
              accountRoleChipClass(account.role),
            )}
          >
            {accountRoleLabel(account.role, language)}
          </span>
        </div>
        <div className="flex shrink-0 items-center">
          {showReorder ? (
            <>
              <IconButton
                ref={upRef}
                variant="ghost"
                size="touch"
                disabled={!canMoveUp}
                onClick={() => move(-1)}
                aria-label={label("insights.accounts.moveUp")}
              >
                <ChevronUp size={18} aria-hidden="true" />
              </IconButton>
              <IconButton
                ref={downRef}
                variant="ghost"
                size="touch"
                disabled={!canMoveDown}
                onClick={() => move(1)}
                aria-label={label("insights.accounts.moveDown")}
              >
                <ChevronDown size={18} aria-hidden="true" />
              </IconButton>
            </>
          ) : null}
          <IconButton
            variant="ghost"
            size="touch"
            onClick={onEdit}
            aria-label={label("insights.accounts.edit")}
          >
            <Pencil size={16} aria-hidden="true" />
          </IconButton>
        </div>
      </header>

      <div className="min-w-0">
        {balance ? (
          <>
            <p className="text-xs font-medium text-[var(--app-text-muted)]">
              {balance.estimated
                ? t("bank.accounts.estimated", language)
                : t("insights.balance.latest", language).replace(
                    "{date}",
                    formatShortDate(balance.date, language),
                  )}
            </p>
            <p className="app-money mt-1 break-words text-2xl font-semibold text-[var(--app-text)]">
              {formatCurrency(balance.amount)}
            </p>
            {balance.estimated && trend ? (
              <p className="app-money mt-1 break-words text-xs text-[var(--app-text-muted)]">
                {formatMessage(
                  "bank.accounts.lastBalance",
                  {
                    amount: formatCurrency(trend.latest.amount),
                    date: formatShortDate(trend.latest.date, language),
                  },
                  language,
                )}
              </p>
            ) : null}
            {balance.estimated && !trend && estimate?.base.kind === "reported" ? (
              <p className="app-money mt-1 break-words text-xs text-[var(--app-text-muted)]">
                {formatMessage(
                  "bank.accounts.reportedBalance",
                  {
                    amount: formatCurrency(estimate.base.amount),
                    date: formatShortDate(estimate.base.date, language),
                  },
                  language,
                )}
              </p>
            ) : null}
          </>
        ) : (
          <p className="text-sm text-[var(--app-text-muted)]">
            {t("insights.balance.empty", language)}
          </p>
        )}
        {insight.savingsTarget !== null ? (
          <p className="app-money mt-1 break-words text-xs text-[var(--app-text-muted)]">
            {formatMessage(
              "insights.accounts.savingsTarget",
              {
                month: formatMonthName(monthId, language),
                amount: formatCurrency(insight.savingsTarget),
              },
              language,
            )}
          </p>
        ) : null}
        {insight.change ? <BalanceTrendLine trend={insight.change} language={language} /> : null}
      </div>

      <div className="flex flex-wrap gap-2">
        <Button
          size="sm"
          variant="soft"
          leadingIcon={<Plus size={16} aria-hidden="true" />}
          onClick={onRecord}
          aria-label={formatMessage("insights.accounts.record", { name }, language)}
        >
          {t("insights.balance.record", language)}
        </Button>
        {entries.length ? (
          <Button
            size="sm"
            variant="ghost"
            aria-expanded={historyOpen}
            aria-controls={historyOpen ? historyId : undefined}
            trailingIcon={
              <ChevronDown
                size={16}
                aria-hidden="true"
                className={cn("transition-transform", historyOpen && "rotate-180")}
              />
            }
            onClick={() => setHistoryOpen((open) => !open)}
          >
            {t(
              historyOpen ? "insights.accounts.hideHistory" : "insights.accounts.showHistory",
              language,
            )}
          </Button>
        ) : null}
        {recentEvents.length ? (
          <Button
            size="sm"
            variant="ghost"
            aria-expanded={movementsOpen}
            aria-controls={movementsOpen ? movementsId : undefined}
            trailingIcon={
              <ChevronDown
                size={16}
                aria-hidden="true"
                className={cn("transition-transform", movementsOpen && "rotate-180")}
              />
            }
            onClick={() => setMovementsOpen((open) => !open)}
          >
            {movementsOpen
              ? t("bank.accounts.hideMovements", language)
              : formatMessage(
                  "bank.accounts.showMovements",
                  { count: recentEvents.length },
                  language,
                )}
          </Button>
        ) : null}
      </div>

      {movementsOpen && recentEvents.length ? (
        <BankMovementsList
          id={movementsId}
          label={formatMessage("bank.accounts.movementsLabel", { name }, language)}
          events={recentEvents}
          language={language}
          timeZone={timeZone}
        />
      ) : null}

      {historyOpen && entries.length ? (
        <div id={historyId}>
          <BalanceHistory language={language} entries={entries} onDelete={onDeleteEntry} />
        </div>
      ) : null}
    </Surface>
  );
}
