import { createHash, randomBytes } from "node:crypto";
import type { AppSupabaseClient, Database, UUID } from "@/data/supabase/database.types";

// Token personal con el que MacroDroid llama a /api/bank-notifications. Solo
// se guarda su SHA-256: el token en claro se enseña una vez al crearlo.
export const BANK_TOKEN_BYTES = 32;
// 32 bytes en base64url sin relleno.
const TOKEN_PATTERN = /^[A-Za-z0-9_-]{43}$/;

export { BANK_ALERT_THRESHOLD_MAX } from "@/domain/bank-events";

export type BankIngestTokenRow = Database["public"]["Tables"]["bank_ingest_tokens"]["Row"];

// Lo que la app ve de su token: nunca el token ni su hash.
export type BankIngestStatus = {
  active: boolean;
  createdAt: string | null;
  lastUsedAt: string | null;
  alertsEnabled: boolean;
  alertThreshold: number;
};

export const INACTIVE_BANK_INGEST_STATUS: BankIngestStatus = {
  active: false,
  createdAt: null,
  lastUsedAt: null,
  alertsEnabled: true,
  alertThreshold: 0,
};

const STATUS_COLUMNS = "created_at, last_used_at, alert_threshold, alerts_enabled";

export function createBankIngestToken() {
  return randomBytes(BANK_TOKEN_BYTES).toString("base64url");
}

export function hashBankIngestToken(token: string) {
  return createHash("sha256").update(token, "utf8").digest("hex");
}

export function isBankIngestTokenFormat(value: string) {
  return TOKEN_PATTERN.test(value);
}

// "Authorization: Bearer <token>". null si no llega o no tiene la forma de
// un token (sin consultar la base de datos).
export function readBearerToken(request: Request) {
  const header = request.headers.get("authorization") ?? "";
  const match = /^Bearer\s+(\S+)\s*$/i.exec(header);
  return match && isBankIngestTokenFormat(match[1]) ? match[1] : null;
}

export async function findBankIngestToken(
  admin: AppSupabaseClient,
  token: string,
): Promise<BankIngestTokenRow | null> {
  const { data, error } = await admin
    .from("bank_ingest_tokens")
    .select("user_id, token_hash, created_at, last_used_at, alert_threshold, alerts_enabled")
    .eq("token_hash", hashBankIngestToken(token))
    .maybeSingle();
  if (error) throw error;
  return data;
}

// Crea o rota el token: el hash nuevo sustituye al anterior y se olvida el
// último uso. Los ajustes del aviso se conservan.
export async function saveBankIngestToken(
  admin: AppSupabaseClient,
  userId: UUID,
  token: string,
  now: Date = new Date(),
): Promise<BankIngestStatus> {
  const { data, error } = await admin
    .from("bank_ingest_tokens")
    .upsert(
      {
        user_id: userId,
        token_hash: hashBankIngestToken(token),
        created_at: now.toISOString(),
        last_used_at: null,
      },
      { onConflict: "user_id" },
    )
    .select(STATUS_COLUMNS)
    .single();
  if (error) throw error;
  return toBankIngestStatus(data);
}

export async function touchBankIngestToken(
  admin: AppSupabaseClient,
  userId: UUID,
  now: Date = new Date(),
) {
  const { error } = await admin
    .from("bank_ingest_tokens")
    .update({ last_used_at: now.toISOString() })
    .eq("user_id", userId);
  if (error) throw error;
}

// null si el usuario no tiene token.
export async function updateBankAlertSettings(
  admin: AppSupabaseClient,
  userId: UUID,
  changes: { alertsEnabled?: boolean; alertThreshold?: number },
): Promise<BankIngestStatus | null> {
  const { data, error } = await admin
    .from("bank_ingest_tokens")
    .update({
      ...(changes.alertsEnabled === undefined ? {} : { alerts_enabled: changes.alertsEnabled }),
      ...(changes.alertThreshold === undefined ? {} : { alert_threshold: changes.alertThreshold }),
    })
    .eq("user_id", userId)
    .select(STATUS_COLUMNS)
    .maybeSingle();
  if (error) throw error;
  return data ? toBankIngestStatus(data) : null;
}

// Con el cliente de la sesión: la RLS solo deja ver la fila propia.
export async function readBankIngestStatus(
  client: AppSupabaseClient,
  userId: UUID,
): Promise<BankIngestStatus> {
  const { data, error } = await client
    .from("bank_ingest_tokens")
    .select(STATUS_COLUMNS)
    .eq("user_id", userId)
    .maybeSingle();
  if (error) throw error;
  return data ? toBankIngestStatus(data) : INACTIVE_BANK_INGEST_STATUS;
}

export async function deleteBankIngestToken(client: AppSupabaseClient, userId: UUID) {
  const { error } = await client.from("bank_ingest_tokens").delete().eq("user_id", userId);
  if (error) throw error;
}

function toBankIngestStatus(
  row: Pick<BankIngestTokenRow, "created_at" | "last_used_at" | "alert_threshold" | "alerts_enabled">,
): BankIngestStatus {
  const threshold = Number(row.alert_threshold);
  return {
    active: true,
    createdAt: row.created_at,
    lastUsedAt: row.last_used_at,
    alertsEnabled: row.alerts_enabled,
    alertThreshold: Number.isFinite(threshold) ? threshold : 0,
  };
}
