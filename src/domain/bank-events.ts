import { isBankSource, type BalanceAccountView } from "./balance-accounts";
import {
  BANK_EVENT_KINDS,
  BANK_EVENT_STATUSES,
  type BankEventDirection,
  type BankEventKind,
  type BankEventStatus,
} from "./bank-notifications";
import { zonedDateParts } from "./calendar";
import type { BankSource } from "./types";

// Margen máximo (en euros) del aviso de la cuenta de recibos.
export const BANK_ALERT_THRESHOLD_MAX = 10_000;

// Movimiento leído de una notificación del banco (tabla `bank_events`). No
// vive en el store: lo escribe el servidor y la app lo lee y marca su estado.
export type BankEvent = {
  id: string;
  bank: BankSource;
  kind: BankEventKind;
  direction: BankEventDirection;
  // Siempre positivo.
  amount: number;
  merchant: string | null;
  cardLast4: string | null;
  reportedBalance: number | null;
  occurredAt: string;
  status: BankEventStatus;
  summary: string | null;
  // Cuenta elegida a mano al revisarlo; null: la que resuelve
  // `resolveBankEventAccount`.
  accountId: string | null;
  createdAt: string;
};

type AccountForResolution = Pick<BalanceAccountView, "id" | "role" | "bankSource" | "cardLast4">;

// Cuenta a la que va un movimiento: la elegida a mano; si no, la de esa
// tarjeta; si no, la única de ese banco; con varias, la del día a día para
// las compras y la de recibos para los recibos. null: sin asignar (queda por
// revisar).
export function resolveBankEventAccount(
  event: Pick<BankEvent, "bank" | "kind" | "cardLast4" | "accountId">,
  accounts: AccountForResolution[],
): string | null {
  if (event.accountId) {
    return accounts.some((account) => account.id === event.accountId) ? event.accountId : null;
  }

  const sameBank = accounts.filter((account) => account.bankSource === event.bank);
  if (event.cardLast4) {
    const byCard = accounts.filter((account) => account.cardLast4 === event.cardLast4);
    const narrowed = byCard.length > 1 ? byCard.filter((account) => sameBank.includes(account)) : byCard;
    if (narrowed.length === 1) return narrowed[0].id;
  }
  if (sameBank.length === 1) return sameBank[0].id;

  const role =
    event.kind === "purchase" ? "spending" : event.kind === "direct_debit" ? "bills" : null;
  const byRole = role ? sameBank.filter((account) => account.role === role) : [];
  return byRole.length === 1 ? byRole[0].id : null;
}

// Día (YYYY-MM-DD) en que pasó un movimiento en la zona del usuario: la misma
// en el servidor y en la app (la de sus avisos).
export function bankEventLocalDate(event: Pick<BankEvent, "occurredAt">, timeZone: string) {
  return zonedDateParts(new Date(event.occurredAt), timeZone).date;
}

export function signedBankEventAmount(event: Pick<BankEvent, "direction" | "amount">) {
  return event.direction === "in" ? event.amount : -event.amount;
}

export type BalanceEstimateBase =
  | { kind: "checkin"; amount: number; date: string }
  | { kind: "reported"; amount: number; date: string; eventId: string };

// Saldo anotado de una cuenta. `recordedAt` es cuándo se anotó
// (`updatedAt`): si fue ese mismo día, solo incluye lo de antes de ese
// momento.
export type BalanceCheckpoint = { date: string; amount: number; recordedAt?: string };

// El movimiento pasó después del saldo anotado: un día posterior o, si el
// saldo se anotó ese mismo día, después de anotarlo. Un saldo de un día
// pasado (anotado más tarde) incluye todo ese día.
export function isAfterCheckin(
  event: Pick<BankEvent, "occurredAt">,
  checkin: Pick<BalanceCheckpoint, "date" | "recordedAt"> | null | undefined,
  timeZone: string,
) {
  if (!checkin) return true;
  const date = bankEventLocalDate(event, timeZone);
  if (date !== checkin.date) return date > checkin.date;
  const recordedAt = checkin.recordedAt ? Date.parse(checkin.recordedAt) : Number.NaN;
  if (Number.isNaN(recordedAt)) return false;
  if (zonedDateParts(new Date(recordedAt), timeZone).date !== checkin.date) return false;
  return Date.parse(event.occurredAt) > recordedAt;
}

export type AccountBalanceEstimate = {
  amount: number;
  // De dónde parte: el último saldo anotado o el último que dio el banco.
  base: BalanceEstimateBase;
  // Movimientos sumados o restados desde esa base, del más antiguo al último.
  movements: BankEvent[];
  // Hay movimientos después del saldo anotado: el importe es estimado.
  estimated: boolean;
  // Día del último dato usado (saldo o movimiento).
  asOf: string;
};

// Saldo estimado de una cuenta: el último saldo anotado menos lo que salió y
// más lo que entró después (`isAfterCheckin`: los días siguientes y, si se
// anotó ese mismo día, lo de después de anotarlo), sin los ignorados. Un
// movimiento que trae el saldo del banco lo sustituye desde ahí. Sin saldo
// anotado ni saldo del banco no hay estimación. `events` son solo los de esa
// cuenta.
export function estimateAccountBalance({
  checkins,
  events,
  timeZone,
}: {
  // Saldos anotados, del más antiguo al más reciente.
  checkins: BalanceCheckpoint[];
  events: BankEvent[];
  timeZone: string;
}): AccountBalanceEstimate | null {
  const checkin = checkins.at(-1);
  let base: BalanceEstimateBase | null = checkin
    ? { kind: "checkin", amount: checkin.amount, date: checkin.date }
    : null;
  let amount = checkin?.amount ?? null;
  let movements: BankEvent[] = [];
  let asOf = checkin?.date ?? null;
  let afterCheckin = false;

  const ordered = events
    .filter((event) => event.status !== "ignored")
    .sort((a, b) => a.occurredAt.localeCompare(b.occurredAt));
  for (const event of ordered) {
    // El saldo anotado ya incluye lo de antes.
    if (!isAfterCheckin(event, checkin, timeZone)) continue;
    const date = bankEventLocalDate(event, timeZone);
    afterCheckin = true;
    if (event.reportedBalance !== null) {
      amount = event.reportedBalance;
      base = { kind: "reported", amount, date, eventId: event.id };
      movements = [];
      asOf = date;
      continue;
    }
    if (amount === null) continue;
    amount += signedBankEventAmount(event);
    movements.push(event);
    asOf = date;
  }

  if (amount === null || !base || !asOf) return null;
  return {
    amount: Math.round(amount * 100) / 100,
    base,
    movements,
    estimated: afterCheckin && (base.kind === "reported" || movements.length > 0),
    asOf,
  };
}

// Movimientos de una cuenta desde su último saldo anotado (todos, también los
// ignorados, para listarlos), del más reciente al más antiguo.
export function bankEventsSince(
  events: BankEvent[],
  checkin: Pick<BalanceCheckpoint, "date" | "recordedAt"> | null,
  timeZone: string,
) {
  return events
    .filter((event) => isAfterCheckin(event, checkin, timeZone))
    .sort((a, b) => b.occurredAt.localeCompare(a.occurredAt));
}

// Un movimiento tal como llega de la base de datos o de la caché del
// dispositivo (sin confiar en su forma). null si falta algo imprescindible.
export function sanitizeBankEvent(value: unknown): BankEvent | null {
  if (!value || typeof value !== "object" || Array.isArray(value)) return null;
  const raw = value as Record<string, unknown>;
  const amount = Number(raw.amount);
  const reportedBalance =
    raw.reportedBalance === null || raw.reportedBalance === undefined
      ? null
      : Number(raw.reportedBalance);
  if (
    typeof raw.id !== "string" ||
    !raw.id ||
    !isBankSource(raw.bank) ||
    !(BANK_EVENT_KINDS as readonly unknown[]).includes(raw.kind) ||
    (raw.direction !== "out" && raw.direction !== "in") ||
    !Number.isFinite(amount) ||
    amount <= 0 ||
    (reportedBalance !== null && !Number.isFinite(reportedBalance)) ||
    typeof raw.occurredAt !== "string" ||
    Number.isNaN(Date.parse(raw.occurredAt)) ||
    !(BANK_EVENT_STATUSES as readonly unknown[]).includes(raw.status)
  ) {
    return null;
  }
  return {
    id: raw.id,
    bank: raw.bank as BankEvent["bank"],
    kind: raw.kind as BankEvent["kind"],
    direction: raw.direction,
    amount: Math.round(amount * 100) / 100,
    merchant: typeof raw.merchant === "string" ? raw.merchant : null,
    cardLast4: typeof raw.cardLast4 === "string" && /^\d{4}$/.test(raw.cardLast4) ? raw.cardLast4 : null,
    reportedBalance: reportedBalance === null ? null : Math.round(reportedBalance * 100) / 100,
    occurredAt: new Date(raw.occurredAt).toISOString(),
    status: raw.status as BankEvent["status"],
    summary: typeof raw.summary === "string" ? raw.summary : null,
    accountId: typeof raw.accountId === "string" && raw.accountId ? raw.accountId : null,
    createdAt: typeof raw.createdAt === "string" ? raw.createdAt : String(raw.occurredAt),
  };
}
