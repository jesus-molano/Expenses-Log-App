import type { AppSupabaseClient, Database, UUID } from "@/data/supabase/database.types";
import { sanitizeBankEvent, type BankEvent } from "@/domain/bank-events";
import type { BankEventStatus, ParsedBankEvent } from "@/domain/bank-notifications";

export type BankEventRow = Database["public"]["Tables"]["bank_events"]["Row"];

// Lo que la app y el aviso leen de cada movimiento (sin dedupe_key ni user_id).
export const BANK_EVENT_COLUMNS =
  "id, bank, kind, direction, amount, merchant, card_last4, reported_balance, occurred_at, status, summary, account_id, created_at";

// Movimientos que se guardan, y los que la app lee y cachea.
export const BANK_EVENT_RETENTION_DAYS = 180;
export const BANK_EVENTS_CLIENT_DAYS = 60;
export const BANK_EVENTS_CLIENT_LIMIT = 200;
// Notificaciones guardadas por usuario y hora.
export const BANK_EVENTS_HOURLY_LIMIT = 60;

const DAY_MS = 24 * 60 * 60 * 1000;

export function toBankEvent(row: Partial<BankEventRow>): BankEvent | null {
  return sanitizeBankEvent({
    id: row.id,
    bank: row.bank,
    kind: row.kind,
    direction: row.direction,
    amount: row.amount,
    merchant: row.merchant,
    cardLast4: row.card_last4,
    reportedBalance: row.reported_balance,
    occurredAt: row.occurred_at,
    status: row.status,
    summary: row.summary,
    accountId: row.account_id,
    createdAt: row.created_at,
  });
}

export function daysAgo(now: Date, days: number) {
  return new Date(now.getTime() - days * DAY_MS);
}

export async function countRecentBankEvents(
  admin: AppSupabaseClient,
  userId: UUID,
  since: Date,
) {
  const { count, error } = await admin
    .from("bank_events")
    .select("id", { count: "exact", head: true })
    .eq("user_id", userId)
    .gte("created_at", since.toISOString());
  if (error) throw error;
  return count ?? 0;
}

// Ya hay un movimiento del usuario con alguna de estas claves de duplicado.
export async function hasBankEventWithKeys(
  admin: AppSupabaseClient,
  userId: UUID,
  dedupeKeys: string[],
) {
  if (!dedupeKeys.length) return false;
  const { count, error } = await admin
    .from("bank_events")
    .select("id", { count: "exact", head: true })
    .eq("user_id", userId)
    .in("dedupe_key", dedupeKeys);
  if (error) throw error;
  return (count ?? 0) > 0;
}

// Guarda el movimiento si no estaba ya (misma clave de duplicado). Devuelve
// el movimiento guardado o null si era un duplicado.
export async function insertBankEvent(
  admin: AppSupabaseClient,
  userId: UUID,
  parsed: ParsedBankEvent,
  { status, accountId }: { status: BankEventStatus; accountId: string | null },
): Promise<BankEvent | null> {
  const { data, error } = await admin
    .from("bank_events")
    .upsert(
      {
        user_id: userId,
        dedupe_key: parsed.dedupeKey,
        bank: parsed.bank,
        kind: parsed.kind,
        direction: parsed.direction,
        amount: parsed.amount,
        merchant: parsed.merchant,
        card_last4: parsed.cardLast4,
        reported_balance: parsed.reportedBalance,
        occurred_at: parsed.occurredAt,
        status,
        summary: parsed.summary,
        account_id: accountId,
      },
      { onConflict: "user_id,dedupe_key", ignoreDuplicates: true },
    )
    .select(BANK_EVENT_COLUMNS);
  if (error) throw error;
  const row = data?.[0];
  return row ? toBankEvent(row) : null;
}

// Retención: lo anterior a 180 días se borra al guardar uno nuevo.
export async function pruneOldBankEvents(admin: AppSupabaseClient, userId: UUID, now: Date) {
  const { error } = await admin
    .from("bank_events")
    .delete()
    .eq("user_id", userId)
    .lt("occurred_at", daysAgo(now, BANK_EVENT_RETENTION_DAYS).toISOString());
  if (error) throw error;
}

// Los movimientos de los últimos `days` días, del más reciente al más
// antiguo. Con el cliente de la sesión la RLS ya limita al usuario.
export async function listBankEvents(
  client: AppSupabaseClient,
  userId: UUID,
  { now = new Date(), days = BANK_EVENTS_CLIENT_DAYS, limit = BANK_EVENTS_CLIENT_LIMIT } = {},
): Promise<BankEvent[]> {
  const { data, error } = await client
    .from("bank_events")
    .select(BANK_EVENT_COLUMNS)
    .eq("user_id", userId)
    .gte("occurred_at", daysAgo(now, days).toISOString())
    .order("occurred_at", { ascending: false })
    .limit(limit);
  if (error) throw error;
  return (data ?? []).flatMap((row) => {
    const event = toBankEvent(row);
    return event ? [event] : [];
  });
}

export type BankEventChanges = { status?: BankEventStatus; accountId?: string | null };

// Cambia el estado o la cuenta de un movimiento propio. Con `fromStatuses`
// solo si sigue en uno de esos estados: así dos dispositivos no aplican el
// mismo movimiento dos veces. Devuelve el movimiento cambiado o null.
export async function updateBankEvent(
  client: AppSupabaseClient,
  userId: UUID,
  eventId: UUID,
  changes: BankEventChanges,
  fromStatuses?: BankEventStatus[],
): Promise<BankEvent | null> {
  let query = client
    .from("bank_events")
    .update({
      ...(changes.status ? { status: changes.status } : {}),
      ...(changes.accountId === undefined ? {} : { account_id: changes.accountId }),
    })
    .eq("user_id", userId)
    .eq("id", eventId);
  if (fromStatuses?.length) query = query.in("status", fromStatuses);
  const { data, error } = await query.select(BANK_EVENT_COLUMNS);
  if (error) throw error;
  const row = data?.[0];
  return row ? toBankEvent(row) : null;
}
