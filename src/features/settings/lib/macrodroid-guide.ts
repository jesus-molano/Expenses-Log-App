import { BANK_NOTIFICATIONS_PATH } from "@/data/bank/bank-token-client";
import type { AppLanguage } from "@/domain/types";
import { t, type TranslationKey } from "@/shared/i18n";

// Pasos de MacroDroid, en orden. Las variables de la notificación se eligen
// con su botón de texto mágico: no se escribe su sintaxis a mano.
export const MACRODROID_STEP_KEYS = [
  "bank.settings.steps.install",
  "bank.settings.steps.trigger",
  "bank.settings.steps.action",
  "bank.settings.steps.header",
  "bank.settings.steps.body",
  "bank.settings.steps.battery",
  "bank.settings.steps.test",
] as const satisfies readonly TranslationKey[];

export type MacroDroidStep = { key: (typeof MACRODROID_STEP_KEYS)[number]; text: string };

export function macroDroidSteps(language: AppLanguage): MacroDroidStep[] {
  return MACRODROID_STEP_KEYS.map((key) => ({ key, text: t(key, language) }));
}

// URL absoluta que se pega en MacroDroid.
export function bankNotificationsEndpoint(origin: string) {
  return `${origin.replace(/\/+$/, "")}${BANK_NOTIFICATIONS_PATH}`;
}

// Cuerpo JSON de la petición, con un hueco por variable de MacroDroid.
export function macroDroidBodyTemplate(language: AppLanguage) {
  return JSON.stringify(
    {
      app: `<${t("bank.settings.bodyApp", language)}>`,
      title: `<${t("bank.settings.bodyTitle", language)}>`,
      text: `<${t("bank.settings.bodyText", language)}>`,
    },
    null,
    2,
  );
}
