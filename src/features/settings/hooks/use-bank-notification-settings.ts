"use client";

import { useCallback, useEffect, useState } from "react";
import {
  BankTokenApiError,
  createBankToken,
  fetchBankTokenStatus,
  revokeBankToken,
  testBankNotification,
  updateBankAlerts,
  type BankTokenStatus,
} from "@/data/bank/bank-token-client";
import { BANK_ALERT_THRESHOLD_MAX } from "@/domain/bank-events";
import { isIgnoredBankNotification } from "@/domain/bank-notifications";
import type { AppLanguage } from "@/domain/types";
import { formatMessage, t } from "@/shared/i18n";
import { formatMoneyInput, parseMoneyInput } from "@/shared/money";
import {
  bankEventSummary,
  bankIgnoreReasonLabel,
  bankSourceLabel,
} from "@/features/bank/lib/bank-event-labels";

// "ready": hay sesión y Supabase; "signed-out": hace falta entrar con Google;
// "unavailable": el servidor no tiene Supabase (modo local).
export type BankSettingsState = "loading" | "ready" | "signed-out" | "unavailable" | "error";

type Feedback = { tone: "success" | "error"; message: string };

function stateForError(error: unknown): BankSettingsState {
  if (error instanceof BankTokenApiError) {
    if (error.status === 401) return "signed-out";
    if (error.status === 503) return "unavailable";
  }
  return "error";
}

// Ajustes > Notificaciones del banco: estado del token, activarlo (el token
// se enseña una sola vez), probarlo, revocarlo y el aviso de la cuenta de
// recibos con su margen.
export function useBankNotificationSettings(language: AppLanguage) {
  const [state, setState] = useState<BankSettingsState>("loading");
  const [status, setStatus] = useState<BankTokenStatus | null>(null);
  // Solo en memoria y solo hasta cerrar la hoja.
  const [token, setToken] = useState<string | null>(null);
  const [busy, setBusy] = useState<"activate" | "revoke" | "test" | "alerts" | null>(null);
  const [feedback, setFeedback] = useState<Feedback | null>(null);
  const [testResult, setTestResult] = useState<Feedback | null>(null);
  const [thresholdText, setThresholdText] = useState("0");

  const applyStatus = useCallback(
    (next: BankTokenStatus) => {
      setStatus(next);
      setState("ready");
      setThresholdText(formatMoneyInput(next.alertThreshold, language));
    },
    [language],
  );

  const refresh = useCallback(async () => {
    try {
      applyStatus(await fetchBankTokenStatus());
    } catch (error) {
      setState(stateForError(error));
    }
  }, [applyStatus]);

  useEffect(() => {
    const timer = window.setTimeout(() => void refresh(), 0);
    return () => window.clearTimeout(timer);
  }, [refresh]);

  async function run(kind: NonNullable<typeof busy>, action: () => Promise<void>) {
    setBusy(kind);
    setFeedback(null);
    try {
      await action();
    } catch (error) {
      const next = stateForError(error);
      if (next !== "error") setState(next);
      setFeedback({ tone: "error", message: t("bank.settings.saveFailed", language) });
    } finally {
      setBusy(null);
    }
  }

  // Crea el token o lo rota: el anterior deja de valer.
  function activate() {
    return run("activate", async () => {
      const created = await createBankToken();
      setToken(created.token);
      setTestResult(null);
      applyStatus(created);
    });
  }

  function revoke() {
    return run("revoke", async () => {
      applyStatus(await revokeBankToken());
      setToken(null);
      setTestResult(null);
      setFeedback({ tone: "success", message: t("bank.settings.deactivated", language) });
    });
  }

  // Manda la notificación de ejemplo con el token recién enseñado.
  async function test() {
    if (!token) {
      setTestResult({ tone: "error", message: t("bank.settings.testNeedsToken", language) });
      return;
    }
    setBusy("test");
    setTestResult(null);
    try {
      const parsed = await testBankNotification(token);
      if (isIgnoredBankNotification(parsed)) {
        setTestResult({
          tone: "error",
          message: formatMessage(
            "bank.settings.testIgnored",
            { reason: bankIgnoreReasonLabel(parsed.ignored, language) },
            language,
          ),
        });
        return;
      }
      setTestResult({
        tone: "success",
        message: formatMessage(
          "bank.settings.testResult",
          {
            summary: bankEventSummary(parsed, language),
            bank: bankSourceLabel(parsed.bank, language),
            direction: t(
              parsed.direction === "in"
                ? "bank.settings.directionIn"
                : "bank.settings.directionOut",
              language,
            ),
          },
          language,
        ),
      });
    } catch (error) {
      setTestResult({
        tone: "error",
        message: t(
          error instanceof BankTokenApiError && error.status === 401
            ? "bank.settings.testUnauthorized"
            : "bank.settings.testFailed",
          language,
        ),
      });
    } finally {
      setBusy(null);
    }
  }

  function setAlertsEnabled(alertsEnabled: boolean) {
    return run("alerts", async () => {
      applyStatus(await updateBankAlerts({ alertsEnabled }));
    });
  }

  const threshold = parseMoneyInput(thresholdText);
  const thresholdValid =
    threshold !== null && threshold >= 0 && threshold <= BANK_ALERT_THRESHOLD_MAX;

  function saveThreshold() {
    if (!thresholdValid || threshold === null) {
      setFeedback({ tone: "error", message: t("bank.settings.thresholdInvalid", language) });
      return Promise.resolve();
    }
    return run("alerts", async () => {
      applyStatus(await updateBankAlerts({ alertThreshold: threshold }));
      setFeedback({ tone: "success", message: t("bank.settings.saved", language) });
    });
  }

  // Al cerrar la hoja el token deja de verse.
  function forgetToken() {
    setToken(null);
    setTestResult(null);
    setFeedback(null);
  }

  return {
    state,
    status,
    token,
    busy,
    feedback,
    testResult,
    thresholdText,
    thresholdValid,
    setThresholdText,
    refresh,
    activate,
    revoke,
    test,
    setAlertsEnabled,
    saveThreshold,
    forgetToken,
  };
}

export type BankNotificationSettings = ReturnType<typeof useBankNotificationSettings>;
