import type { BankTokenStatus } from "@/data/bank/bank-token-client";
import type { AppLanguage } from "@/domain/types";
import { formatMessage, t } from "@/shared/i18n";
import type { BankSettingsState } from "../hooks/use-bank-notification-settings";

export function formatBankNoticeDate(value: string, language: AppLanguage) {
  return new Intl.DateTimeFormat(language === "es" ? "es-ES" : "en-GB", {
    day: "numeric",
    month: "short",
    hour: "2-digit",
    minute: "2-digit",
  }).format(new Date(value));
}

// Línea de la fila de Ajustes: activo (y el último aviso), inactivo o por
// qué no se puede usar.
export function bankSettingsDescription(
  state: BankSettingsState,
  status: BankTokenStatus | null,
  language: AppLanguage,
) {
  if (state === "loading") return t("bank.settings.statusLoading", language);
  if (state === "signed-out") return t("bank.settings.statusSignIn", language);
  if (state === "unavailable") return t("bank.settings.statusUnavailable", language);
  if (state === "error" || !status) return t("bank.settings.statusError", language);
  if (!status.active) return t("bank.settings.statusInactive", language);
  return status.lastUsedAt
    ? formatMessage(
        "bank.settings.statusActive",
        { date: formatBankNoticeDate(status.lastUsedAt, language) },
        language,
      )
    : t("bank.settings.statusActiveNever", language);
}
