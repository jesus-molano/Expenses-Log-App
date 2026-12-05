"use client";

import { ArrowLeft } from "lucide-react";
import { useSearchParams } from "next/navigation";
import { Card } from "@/components/ui/Card";
import { OfflineLink } from "@/components/ui/OfflineLink";
import { OfflineStatusChip } from "@/components/ui/OfflineStatusChip";
import { parseAppTab } from "@/shared/app-tabs";
import { t } from "@/shared/i18n";
import { useSettingsController } from "../hooks/use-settings-controller";
import { SettingsDialogs } from "./SettingsDialogs";
import { BankNotificationsRow } from "./bank/BankNotificationsRow";
import {
  AccountRow,
  BackupRows,
  BudgetCycleRow,
  CategoriesRow,
  DangerRows,
  InstallRow,
  LanguageRow,
  NotificationsRow,
  OfflineRow,
  PlanBaseRow,
  RemindersRow,
  ThemeRow,
} from "./SettingsRows";

export function SettingsView() {
  const from = parseAppTab(useSearchParams().get("from"));
  const settings = useSettingsController({ from });

  return (
    <main className="app-page app-page-safe px-4">
      <div className="mx-auto max-w-2xl">
        <OfflineLink
          href={settings.backHref}
          className="app-back-link inline-flex h-10 items-center gap-2 rounded-full px-3 text-sm font-medium"
        >
          <ArrowLeft size={18} />
          {settings.backLabel}
        </OfflineLink>

        <Card variant="section" className="app-settings-card mt-4 p-4">
          <header>
            <div className="flex items-center justify-between gap-3">
              <h1 className="text-2xl font-semibold text-[var(--app-text)]">
                {t("settings.title")}
              </h1>
              <OfflineStatusChip language={settings.currentLanguage} />
            </div>
            <p className="mt-1 text-xs font-medium text-[var(--app-text-muted)]">
              {t("settings.subtitle")}
            </p>
          </header>

          <div className="mt-4 grid gap-2">
            <AccountRow settings={settings} />
            <NotificationsRow settings={settings} />
            <RemindersRow settings={settings} />
            <BankNotificationsRow language={settings.currentLanguage} />
            <InstallRow language={settings.currentLanguage} />
            <OfflineRow language={settings.currentLanguage} />
            <PlanBaseRow language={settings.currentLanguage} />
            <BudgetCycleRow settings={settings} />
            <CategoriesRow language={settings.currentLanguage} />
            <ThemeRow settings={settings} />
            <LanguageRow settings={settings} />
            <BackupRows language={settings.currentLanguage} />
            <DangerRows settings={settings} />
          </div>

          <div role="status" aria-live="polite">
            {settings.message ? (
              <p className="mt-3 rounded-2xl bg-[var(--app-panel-soft-alpha)] p-3 text-sm leading-relaxed text-[var(--app-text)] ring-1 ring-[var(--app-border)]">
                {settings.message}
              </p>
            ) : null}
          </div>
        </Card>
      </div>

      <SettingsDialogs settings={settings} />
    </main>
  );
}
