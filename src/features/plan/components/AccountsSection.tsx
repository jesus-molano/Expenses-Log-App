import { Plus, RefreshCw } from "lucide-react";
import { Button } from "@/components/ui/Button";
import { IconButton } from "@/components/ui/IconButton";
import type { AppLanguage } from "@/domain/types";
import { t } from "@/shared/i18n";
import { cn } from "@/shared/ui";
import {
  accountInsight,
  type AccountSummary,
  type BillsCoverage,
} from "../lib/account-summary";
import type { BalanceEntry } from "../lib/balance-log";
import { AccountCard } from "./AccountCard";
import { BillsCoverageCard } from "./BillsCoverageCard";
import { PlanEmptyLine } from "./PlanSectionList";

// Cuentas del banco: el saldo de cada una y, para las de recibos, si llega a
// lo que queda por pagar este mes. Con las notificaciones del banco, también
// lo que hay por revisar y un botón para traer los últimos movimientos.
export function AccountsSection({
  language,
  monthId,
  timeZone,
  summaries,
  coverage,
  savingsTarget,
  bankReview,
  refreshingBank = false,
  onRefreshBank,
  onAdd,
  onRecord,
  onEdit,
  onMove,
  onDeleteEntry,
}: {
  language: AppLanguage;
  // Mes activo.
  monthId: string;
  timeZone: string;
  summaries: AccountSummary[];
  coverage: BillsCoverage | null;
  savingsTarget: number;
  // "Por revisar": movimientos del banco sin asignar.
  bankReview?: React.ReactNode;
  refreshingBank?: boolean;
  // Solo con las notificaciones del banco disponibles.
  onRefreshBank?: () => void;
  onAdd: () => void;
  onRecord: (accountId: string) => void;
  onEdit: (accountId: string) => void;
  onMove: (accountId: string, direction: -1 | 1) => void;
  onDeleteEntry: (accountId: string, entry: BalanceEntry) => void;
}) {
  const addButton = (
    <Button
      size="sm"
      variant="soft"
      className="shrink-0"
      leadingIcon={<Plus size={16} aria-hidden="true" />}
      onClick={onAdd}
    >
      {t("insights.accounts.add", language)}
    </Button>
  );

  return (
    <section className="min-w-0" aria-labelledby="accounts-title">
      <header className="flex flex-wrap items-end justify-between gap-3 px-1">
        <div className="min-w-0 flex-1 basis-56">
          <h2 id="accounts-title" className="app-plan-section-title text-[var(--app-text)]">
            {t("insights.accounts.title", language)}
          </h2>
          <p className="mt-1 text-sm text-[var(--app-text-muted)]">
            {t("insights.accounts.subtitle", language)}
          </p>
        </div>
        <div className="flex shrink-0 items-center gap-1">
          {onRefreshBank ? (
            <IconButton
              variant="ghost"
              size="touch"
              onClick={onRefreshBank}
              disabled={refreshingBank}
              aria-label={t("bank.accounts.refresh", language)}
            >
              <RefreshCw
                size={17}
                aria-hidden="true"
                className={cn(refreshingBank && "motion-safe:animate-spin")}
              />
            </IconButton>
          ) : null}
          {summaries.length ? addButton : null}
        </div>
      </header>

      {bankReview}

      {summaries.length ? (
        <>
          {coverage ? (
            <BillsCoverageCard coverage={coverage} monthId={monthId} language={language} />
          ) : null}
          <ul className="mt-4 grid gap-3">
            {summaries.map((summary, index) => (
              <li key={summary.account.id} className="min-w-0">
                <AccountCard
                  summary={summary}
                  insight={accountInsight(summary, { savingsTarget })}
                  monthId={monthId}
                  language={language}
                  timeZone={timeZone}
                  position={index}
                  showReorder={summaries.length > 1}
                  canMoveUp={index > 0}
                  canMoveDown={index < summaries.length - 1}
                  onRecord={() => onRecord(summary.account.id)}
                  onEdit={() => onEdit(summary.account.id)}
                  onMove={(direction) => onMove(summary.account.id, direction)}
                  onDeleteEntry={(entry) => onDeleteEntry(summary.account.id, entry)}
                />
              </li>
            ))}
          </ul>
        </>
      ) : (
        <div className="mt-4 grid justify-items-start gap-3">
          <div className="w-full">
            <PlanEmptyLine>{t("insights.accounts.empty", language)}</PlanEmptyLine>
          </div>
          {addButton}
        </div>
      )}
    </section>
  );
}
