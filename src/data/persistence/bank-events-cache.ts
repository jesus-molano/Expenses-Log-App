import type { BankEvent } from "@/domain/bank-events";
import { sanitizeBankEvents } from "@/data/bank/bank-events-client";

// Últimos movimientos del banco leídos en este dispositivo, para verlos sin
// conexión. Van con la cuenta de los datos del dispositivo: los de otra cuenta
// no se enseñan. No se sincroniza.
export const BANK_EVENTS_CACHE_KEY = "expense-bank-events-v1";

type BankEventsCache = { ownerId: string; events: BankEvent[]; fetchedAt: string };

export function readBankEventsCache(ownerId: string | null): BankEvent[] {
  if (!ownerId) return [];
  try {
    const raw = window.localStorage.getItem(BANK_EVENTS_CACHE_KEY);
    if (!raw) return [];
    const value = JSON.parse(raw) as Partial<BankEventsCache>;
    return value.ownerId === ownerId && Array.isArray(value.events)
      ? sanitizeBankEvents(value.events)
      : [];
  } catch {
    return [];
  }
}

export function writeBankEventsCache(ownerId: string | null, events: BankEvent[], now = new Date()) {
  if (!ownerId) {
    clearBankEventsCache();
    return;
  }
  try {
    const cache: BankEventsCache = { ownerId, events, fetchedAt: now.toISOString() };
    window.localStorage.setItem(BANK_EVENTS_CACHE_KEY, JSON.stringify(cache));
  } catch {
    // Sin localStorage solo se pierde la vista sin conexión.
  }
}

export function clearBankEventsCache() {
  try {
    window.localStorage.removeItem(BANK_EVENTS_CACHE_KEY);
  } catch {
    // Nada que borrar.
  }
}
