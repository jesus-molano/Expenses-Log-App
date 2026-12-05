"use client";

import { type FormEvent, useId, useState } from "react";
import { FlaskConical, KeyRound, PowerOff, RefreshCw } from "lucide-react";
import { Button } from "@/components/ui/Button";
import { ConfirmActionDialog } from "@/components/ui/ConfirmActionDialog";
import { Field } from "@/components/ui/Field";
import { MoneyInput } from "@/components/ui/MoneyInput";
import { Sheet } from "@/components/ui/Sheet";
import { Surface } from "@/components/ui/Surface";
import type { AppLanguage } from "@/domain/types";
import { t } from "@/shared/i18n";
import { cn } from "@/shared/ui";
import type { BankNotificationSettings } from "../../hooks/use-bank-notification-settings";
import { bankSettingsDescription } from "../../lib/bank-settings";
import {
  bankNotificationsEndpoint,
  macroDroidBodyTemplate,
  macroDroidSteps,
} from "../../lib/macrodroid-guide";
import { ReminderSwitchRow } from "../reminders/ReminderSwitchRow";
import { BankTokenCard } from "./BankTokenCard";

// Hoja de las notificaciones del banco: activar (enseña la URL y el token una
// vez), los pasos de MacroDroid, probar, desactivar y el aviso de la cuenta
// de recibos.
export function BankNotificationsSheet({
  settings,
  language,
  onClose,
}: {
  settings: BankNotificationSettings;
  language: AppLanguage;
  onClose: () => void;
}) {
  const titleId = useId();
  const [confirmingRevoke, setConfirmingRevoke] = useState(false);
  // Crear otro token deja sin valer el que tiene MacroDroid: se confirma.
  const [confirmingRotate, setConfirmingRotate] = useState(false);
  const { state, status } = settings;
  const ready = state === "ready" && status !== null;

  return (
    <>
      <Sheet ariaLabelledBy={titleId} onBackdropClick={onClose}>
        <div className="app-sheet-header sticky top-0 z-10 px-5 pb-3 pt-3">
          <div className="app-sheet-handle mx-auto mb-3 sm:hidden" />
          <header className="flex items-start justify-between gap-4">
            <div className="min-w-0">
              <h2 id={titleId} className="text-lg font-semibold text-[var(--app-text)]">
                {t("bank.settings.sheetTitle", language)}
              </h2>
              <p className="mt-0.5 text-sm text-[var(--app-text-muted)]">
                {t("bank.settings.sheetSubtitle", language)}
              </p>
            </div>
            <Button
              type="button"
              onClick={onClose}
              variant="ghost"
              size="sm"
              className="shrink-0 rounded-full"
            >
              {t("common.close", language)}
            </Button>
          </header>
        </div>

        <div className="grid gap-3 px-5 pb-5">
          {state === "signed-out" || state === "unavailable" ? (
            <p className="app-section-card p-3 text-sm leading-relaxed text-[var(--app-text)]">
              {t(
                state === "signed-out" ? "bank.settings.signInHint" : "bank.settings.unavailableHint",
                language,
              )}
            </p>
          ) : null}

          {state === "loading" || state === "error" ? (
            <div className="app-section-card grid justify-items-start gap-2 p-3">
              <p className="text-sm text-[var(--app-text-muted)]">
                {bankSettingsDescription(state, status, language)}
              </p>
              {state === "error" ? (
                <Button size="sm" variant="secondary" onClick={() => void settings.refresh()}>
                  {t("boot.retry", language)}
                </Button>
              ) : null}
            </div>
          ) : null}

          {ready ? (
            <>
              <Surface as="section" variant="section" padding="sm" className="grid gap-3">
                <p className="text-sm font-semibold text-[var(--app-text)]">
                  {bankSettingsDescription(state, status, language)}
                </p>
                <div className="flex flex-wrap gap-2">
                  <Button
                    size="sm"
                    variant={status.active ? "secondary" : "primary"}
                    disabled={settings.busy !== null}
                    leadingIcon={
                      status.active ? (
                        <RefreshCw size={16} aria-hidden="true" />
                      ) : (
                        <KeyRound size={16} aria-hidden="true" />
                      )
                    }
                    onClick={() =>
                      status.active ? setConfirmingRotate(true) : void settings.activate()
                    }
                  >
                    {t(status.active ? "bank.settings.rotate" : "bank.settings.activate", language)}
                  </Button>
                  {status.active ? (
                    <>
                      <Button
                        size="sm"
                        variant="soft"
                        disabled={settings.busy !== null}
                        leadingIcon={<FlaskConical size={16} aria-hidden="true" />}
                        onClick={() => void settings.test()}
                      >
                        {settings.busy === "test"
                          ? t("bank.settings.testing", language)
                          : t("bank.settings.test", language)}
                      </Button>
                      <Button
                        size="sm"
                        variant="danger"
                        disabled={settings.busy !== null}
                        leadingIcon={<PowerOff size={16} aria-hidden="true" />}
                        onClick={() => setConfirmingRevoke(true)}
                      >
                        {t("bank.settings.deactivate", language)}
                      </Button>
                    </>
                  ) : null}
                </div>
                {settings.testResult ? (
                  <FeedbackLine feedback={settings.testResult} />
                ) : null}
              </Surface>

              {settings.token ? (
                <BankTokenCard
                  endpoint={bankNotificationsEndpoint(window.location.origin)}
                  token={settings.token}
                  language={language}
                />
              ) : status.active ? (
                <p className="px-1 text-xs leading-relaxed text-[var(--app-text-muted)]">
                  {t("bank.settings.tokenHidden", language)}
                </p>
              ) : null}

              <MacroDroidSteps language={language} />

              {status.active ? (
                <AlertSettings settings={settings} language={language} />
              ) : null}
            </>
          ) : null}

          <p className="px-1 text-xs leading-relaxed text-[var(--app-text-muted)]">
            {t("bank.settings.privacy", language)}
          </p>
          <div role="status" aria-live="polite">
            {settings.feedback ? <FeedbackLine feedback={settings.feedback} /> : null}
          </div>
        </div>
      </Sheet>

      {confirmingRotate ? (
        <ConfirmActionDialog
          icon={<RefreshCw size={18} />}
          title={t("bank.settings.rotateTitle", language)}
          body={t("bank.settings.rotateBody", language)}
          cancelLabel={t("common.cancel", language)}
          confirmLabel={t("bank.settings.rotateConfirm", language)}
          loading={settings.busy === "activate"}
          onCancel={() => setConfirmingRotate(false)}
          onConfirm={() => {
            void settings.activate().finally(() => setConfirmingRotate(false));
          }}
        />
      ) : null}

      {confirmingRevoke ? (
        <ConfirmActionDialog
          icon={<PowerOff size={18} />}
          title={t("bank.settings.deactivateTitle", language)}
          body={t("bank.settings.deactivateBody", language)}
          cancelLabel={t("common.cancel", language)}
          confirmLabel={t("bank.settings.deactivate", language)}
          loading={settings.busy === "revoke"}
          onCancel={() => setConfirmingRevoke(false)}
          onConfirm={() => {
            void settings.revoke().finally(() => setConfirmingRevoke(false));
          }}
        />
      ) : null}
    </>
  );
}

function FeedbackLine({ feedback }: { feedback: { tone: "success" | "error"; message: string } }) {
  return (
    <p
      className={cn(
        "break-words text-sm font-semibold",
        feedback.tone === "success" ? "text-[var(--app-success)]" : "text-[var(--app-warning)]",
      )}
    >
      {feedback.message}
    </p>
  );
}

function MacroDroidSteps({ language }: { language: AppLanguage }) {
  const titleId = useId();
  return (
    <Surface as="section" variant="section" padding="sm" aria-labelledby={titleId}>
      <h3
        id={titleId}
        className="pt-1 text-xs font-semibold uppercase tracking-wide text-[var(--app-text-muted)]"
      >
        {t("bank.settings.stepsTitle", language)}
      </h3>
      <ol className="mt-2 grid list-decimal gap-2 pl-5 text-sm leading-relaxed text-[var(--app-text)]">
        {macroDroidSteps(language).map((step) => (
          <li key={step.key} className="break-words">
            {step.text}
            {step.key === "bank.settings.steps.body" ? (
              <pre className="mt-2 overflow-x-auto whitespace-pre-wrap break-all rounded-[var(--app-radius-sm)] bg-[var(--app-panel-soft-alpha)] p-2 font-mono text-xs text-[var(--app-text)]">
                {macroDroidBodyTemplate(language)}
              </pre>
            ) : null}
          </li>
        ))}
      </ol>
    </Surface>
  );
}

function AlertSettings({
  settings,
  language,
}: {
  settings: BankNotificationSettings;
  language: AppLanguage;
}) {
  const enabled = settings.status?.alertsEnabled ?? true;

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    void settings.saveThreshold();
  }

  return (
    <Surface as="section" variant="section" padding="sm">
      <ReminderSwitchRow
        title={t("bank.settings.alertsTitle", language)}
        help={t("bank.settings.alertsHelp", language)}
        checked={enabled}
        onCheckedChange={(checked) => void settings.setAlertsEnabled(checked)}
      />
      {enabled ? (
        <form onSubmit={submit} className="grid gap-2 pb-1">
          <Field
            label={t("bank.settings.threshold", language)}
            hint={t("bank.settings.thresholdHint", language)}
          >
            <MoneyInput
              value={settings.thresholdText}
              onValueChange={settings.setThresholdText}
              invalidMessage={t("bank.settings.thresholdInvalid", language)}
              allowZero
              autoComplete="off"
            />
          </Field>
          <Button
            type="submit"
            size="sm"
            variant="secondary"
            className="justify-self-start"
            disabled={settings.busy !== null || !settings.thresholdValid}
          >
            {t("bank.settings.thresholdSave", language)}
          </Button>
        </form>
      ) : null}
    </Surface>
  );
}
