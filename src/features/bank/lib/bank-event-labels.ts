import { BANK_SOURCES } from "@/domain/balance-accounts";
import type { BankEvent } from "@/domain/bank-events";
import {
  BANK_EVENT_KINDS,
  buildBankEventSummary,
  type BankEventKind,
  type BankEventStatus,
  type BankNotificationIgnoreReason,
} from "@/domain/bank-notifications";
import type { AppLanguage, BankSource } from "@/domain/types";
import { t, type TranslationKey } from "@/shared/i18n";

const STATUS_KEYS = {
  new: "bank.statuses.new",
  needs_review: "bank.statuses.needs_review",
  applied: "bank.statuses.applied",
  ignored: "bank.statuses.ignored",
} as const satisfies Record<BankEventStatus, TranslationKey>;

const BANK_KEYS = {
  bbva: "bank.banks.bbva",
  sabadell: "bank.banks.sabadell",
  other: "bank.banks.other",
} as const satisfies Record<BankSource, TranslationKey>;

const REASON_KEYS = {
  empty: "bank.settings.reasons.empty",
  security: "bank.settings.reasons.security",
  promotion: "bank.settings.reasons.promotion",
  no_amount: "bank.settings.reasons.no_amount",
  no_keyword: "bank.settings.reasons.no_keyword",
} as const satisfies Record<BankNotificationIgnoreReason, TranslationKey>;

// "Compra", "Bizum enviado"… en el idioma de la app.
export function bankKindLabels(language: AppLanguage): Record<BankEventKind, string> {
  return Object.fromEntries(
    BANK_EVENT_KINDS.map((kind) => [kind, t(`bank.kinds.${kind}`, language)]),
  ) as Record<BankEventKind, string>;
}

// "Compra 12,00 € · MERCADONA" en el idioma de la app, con los mismos campos
// que la descripción guardada.
export function bankEventSummary(
  event: Pick<BankEvent, "kind" | "amount" | "merchant">,
  language: AppLanguage,
) {
  return buildBankEventSummary(event, bankKindLabels(language));
}

export function bankEventStatusLabel(status: BankEventStatus, language: AppLanguage) {
  return t(STATUS_KEYS[status], language);
}

// Color de la etiqueta de estado, con las clases de chip del sistema.
export function bankEventStatusChipClass(status: BankEventStatus) {
  return {
    new: "app-chip-blue",
    needs_review: "app-chip-orange",
    applied: "app-chip-green",
    ignored: "app-chip-slate",
  }[status];
}

export function bankSourceLabel(bank: BankSource, language: AppLanguage) {
  return t(BANK_KEYS[bank], language);
}

// Opciones de "Notificaciones de": ninguna o uno de los bancos.
export function bankSourceOptions(language: AppLanguage) {
  return [
    { value: "none" as const, label: t("bank.editor.none", language) },
    ...BANK_SOURCES.map((bank) => ({ value: bank, label: bankSourceLabel(bank, language) })),
  ];
}

export function bankIgnoreReasonLabel(reason: BankNotificationIgnoreReason, language: AppLanguage) {
  return t(REASON_KEYS[reason], language);
}

// "Compra · MERCADONA": la descripción sin el importe, para listas que lo
// enseñan aparte con su signo.
export function bankEventTitle(
  event: Pick<BankEvent, "kind" | "merchant">,
  language: AppLanguage,
) {
  const kind = t(`bank.kinds.${event.kind}`, language);
  return event.merchant ? `${kind} · ${event.merchant}` : kind;
}
