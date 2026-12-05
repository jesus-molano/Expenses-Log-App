import { sanitizeBankEvent, type BankEvent } from "@/domain/bank-events";
import type { BankEventStatus } from "@/domain/bank-notifications";

const EVENTS_URL = "/api/bank-notifications/events";

// Lo que responde el servidor al pedir los movimientos: la lista, o que no
// hay sesión (sin cuenta no hay movimientos) o que el servidor no tiene
// Supabase (modo local).
export type BankEventsResult =
  | { status: "ok"; events: BankEvent[] }
  | { status: "signed-out" }
  | { status: "unavailable" };

export class BankEventsApiError extends Error {
  constructor(
    public readonly code: string,
    public readonly status: number,
  ) {
    super(code);
    this.name = "BankEventsApiError";
  }
}

export async function fetchBankEvents(): Promise<BankEventsResult> {
  const response = await fetch(EVENTS_URL, { cache: "no-store" });
  if (response.status === 401) return { status: "signed-out" };
  if (response.status === 503) return { status: "unavailable" };
  const payload = (await response.json().catch(() => null)) as { events?: unknown } | null;
  if (!response.ok || !Array.isArray(payload?.events)) {
    throw new BankEventsApiError("BANK_EVENTS_UNAVAILABLE", response.status);
  }
  return { status: "ok", events: sanitizeBankEvents(payload.events) };
}

export type BankEventChange = {
  status?: BankEventStatus;
  accountId?: string | null;
  // Solo si sigue en uno de estos estados.
  fromStatuses?: BankEventStatus[];
};

// Devuelve el movimiento cambiado, o null si ya no estaba en el estado
// esperado (otro dispositivo lo cambió antes).
export async function updateBankEventRemote(
  id: string,
  change: BankEventChange,
): Promise<BankEvent | null> {
  const response = await fetch(EVENTS_URL, {
    method: "PATCH",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ id, ...change }),
  });
  if (response.status === 409) return null;
  const payload = (await response.json().catch(() => null)) as
    | { event?: unknown; code?: string }
    | null;
  const event = sanitizeBankEvent(payload?.event);
  if (!response.ok || !event) {
    throw new BankEventsApiError(payload?.code ?? "BANK_EVENT_SAVE_FAILED", response.status);
  }
  return event;
}

export function sanitizeBankEvents(values: unknown[]): BankEvent[] {
  return values.flatMap((value) => {
    const event = sanitizeBankEvent(value);
    return event ? [event] : [];
  });
}
