import { NextResponse } from "next/server";
import { z } from "zod";
import {
  BANK_EVENTS_HOURLY_LIMIT,
  countRecentBankEvents,
  hasBankEventWithKeys,
  insertBankEvent,
  listBankEvents,
  pruneOldBankEvents,
} from "@/data/bank/bank-events-store";
import {
  findBankIngestToken,
  readBearerToken,
  touchBankIngestToken,
} from "@/data/bank/bank-ingest-tokens";
import { groupDeliverablePushSubscriptions } from "@/data/push/push-endpoints";
import { deliverToDevices } from "@/data/push/push-delivery";
import type { PushSubscriptionRow } from "@/data/push/push-subscriptions";
import {
  claimReminderDelivery,
  markReminderDelivered,
  releaseReminderDelivery,
} from "@/data/push/reminder-deliveries";
import { configureWebPush } from "@/data/push/web-push-sender";
import { createSupabaseServiceClient } from "@/data/supabase/admin-client";
import type { AppSupabaseClient, UUID } from "@/data/supabase/database.types";
import { listBalanceAccounts } from "@/domain/balance-accounts";
import { resolveBankEventAccount, type BankEvent } from "@/domain/bank-events";
import {
  isIgnoredBankNotification,
  parseBankNotification,
  type ParsedBankEvent,
} from "@/domain/bank-notifications";
import type { ExpenseStore } from "@/domain/types";
import {
  BANK_ALERT_KIND,
  BANK_ALERT_TTL_SECONDS,
  buildBankAlertPayload,
  evaluateBankAlert,
} from "@/features/bank/lib/bank-alert";
import { toReminderStore } from "@/features/expenses/lib/reminder-store";
import { describeError } from "@/shared/describe-error";

export const dynamic = "force-dynamic";
export const runtime = "nodejs";

// Lo que manda MacroDroid: cada texto hasta 1000 caracteres y el cuerpo
// entero hasta 4 KB.
export const MAX_BODY_BYTES = 4 * 1024;
const MAX_FIELD_LENGTH = 1000;
const HOUR_MS = 60 * 60 * 1000;
// Movimientos que se miran para el saldo estimado del aviso.
const ALERT_EVENT_DAYS = 60;
const ALERT_EVENT_LIMIT = 500;

const text = z.string().max(MAX_FIELD_LENGTH);
const bodySchema = z.object({
  app: text.nullish(),
  package: text.nullish(),
  title: text.nullish(),
  text,
  postedAt: z.union([text, z.number()]).nullish(),
  // "Probar" de Ajustes: lee la notificación y devuelve lo leído sin guardarlo.
  dryRun: z.boolean().optional(),
});

const NO_STORE = { "Cache-Control": "no-store" };

function json(body: unknown, status = 200) {
  return NextResponse.json(body, { status, headers: NO_STORE });
}

// Igual sin token, con uno mal formado o con uno que no existe: no se dice
// cuál de los tres.
function unauthorized() {
  return json({ code: "UNAUTHORIZED" }, 401);
}

// Entrada de MacroDroid. Nunca se registran el token ni el cuerpo.
export async function POST(request: Request) {
  const declaredLength = Number(request.headers.get("content-length"));
  if (Number.isFinite(declaredLength) && declaredLength > MAX_BODY_BYTES) {
    return json({ code: "PAYLOAD_TOO_LARGE" }, 413);
  }

  const token = readBearerToken(request);
  if (!token) return unauthorized();

  const admin = createSupabaseServiceClient();
  if (!admin) return json({ code: "BANK_NOTIFICATIONS_NOT_CONFIGURED" }, 503);

  let owner;
  try {
    owner = await findBankIngestToken(admin, token);
  } catch (error) {
    console.error("Could not check a bank notification token", describeError(error));
    return json({ code: "BANK_TOKEN_CHECK_FAILED" }, 500);
  }
  if (!owner) return unauthorized();
  const userId = owner.user_id;

  const raw = await readLimitedText(request, MAX_BODY_BYTES);
  if (raw === null) return json({ code: "PAYLOAD_TOO_LARGE" }, 413);
  const body = bodySchema.safeParse(parseJson(raw));
  if (!body.success) return json({ code: "INVALID_BODY" }, 400);

  const now = new Date();
  const parsed = parseBankNotification(body.data, now);

  if (body.data.dryRun) {
    return json(
      isIgnoredBankNotification(parsed)
        ? { dryRun: true, ignored: true, reason: parsed.ignored }
        : { dryRun: true, parsed: publicParse(parsed) },
    );
  }

  if (isIgnoredBankNotification(parsed)) {
    await touch(admin, userId, now);
    return json({ ignored: true, reason: parsed.ignored });
  }

  try {
    const recent = await countRecentBankEvents(admin, userId, new Date(now.getTime() - HOUR_MS));
    if (recent >= BANK_EVENTS_HOURLY_LIMIT) return json({ code: "RATE_LIMITED" }, 429);
  } catch (error) {
    console.error("Could not count recent bank events", describeError(error));
    return json({ code: "BANK_EVENT_SAVE_FAILED" }, 500);
  }

  const store = await loadStore(admin, userId, now);
  const accountId = store
    ? resolveBankEventAccount({ ...parsed, accountId: null }, listBalanceAccounts(store.finance))
    : null;
  // Sin cuenta a la que apuntarlo queda por revisar. Si no se pudo leer el
  // store, lo decide la app al leerlo.
  const status = parsed.status === "new" && store && !accountId ? "needs_review" : parsed.status;

  let event: BankEvent | null;
  try {
    // La misma notificación llegada justo antes de cambiar de minuto.
    event = (await hasBankEventWithKeys(admin, userId, parsed.nearbyDedupeKeys))
      ? null
      : await insertBankEvent(admin, userId, parsed, { status, accountId });
  } catch (error) {
    console.error("Could not save a bank event", describeError(error));
    return json({ code: "BANK_EVENT_SAVE_FAILED" }, 500);
  }
  if (!event) {
    await touch(admin, userId, now);
    return json({ duplicate: true });
  }

  await Promise.all([touch(admin, userId, now), prune(admin, userId, now)]);

  if (owner.alerts_enabled && store) {
    // El aviso nunca hace fallar la entrada: el movimiento ya está guardado.
    try {
      await sendBankAlert({
        admin,
        userId,
        store,
        event,
        threshold: Number(owner.alert_threshold) || 0,
        now,
      });
    } catch (error) {
      console.error("Could not send a bank alert", { userId, error: describeError(error) });
    }
  }

  return json({ stored: true, status: event.status });
}

// Lo que "Probar" enseña: lo leído, sin la clave de duplicado.
function publicParse(parsed: ParsedBankEvent) {
  return {
    bank: parsed.bank,
    kind: parsed.kind,
    direction: parsed.direction,
    amount: parsed.amount,
    merchant: parsed.merchant,
    cardLast4: parsed.cardLast4,
    reportedBalance: parsed.reportedBalance,
    status: parsed.status,
    summary: parsed.summary,
  };
}

// MacroDroid pega el texto de la notificación tal cual dentro del JSON: si
// trae saltos de línea (Android parte las largas), el JSON deja de ser
// válido. Fuera de las cadenas son espacios y dentro no están permitidos, así
// que cambiarlos por espacios no altera un JSON que ya era válido.
function parseJson(raw: string): unknown {
  for (const candidate of [raw, raw.replace(/[\u0000-\u001f]+/g, " ")]) {
    try {
      return JSON.parse(candidate);
    } catch {
      // Se prueba la siguiente forma.
    }
  }
  return null;
}

// Lee el cuerpo hasta `maxBytes`; null si es más largo (sin leer el resto).
async function readLimitedText(request: Request, maxBytes: number): Promise<string | null> {
  if (!request.body) return "";
  const reader = request.body.getReader();
  const chunks: Uint8Array[] = [];
  let size = 0;
  for (;;) {
    const { done, value } = await reader.read();
    if (done) break;
    size += value.byteLength;
    if (size > maxBytes) {
      await reader.cancel().catch(() => undefined);
      return null;
    }
    chunks.push(value);
  }
  const bytes = new Uint8Array(size);
  let offset = 0;
  for (const chunk of chunks) {
    bytes.set(chunk, offset);
    offset += chunk.byteLength;
  }
  return new TextDecoder().decode(bytes);
}

// Último aviso recibido: lo que enseña Ajustes para saber que MacroDroid
// funciona.
async function touch(admin: AppSupabaseClient, userId: UUID, now: Date) {
  try {
    await touchBankIngestToken(admin, userId, now);
  } catch (error) {
    console.error("Could not update a bank token's last use", describeError(error));
  }
}

async function prune(admin: AppSupabaseClient, userId: UUID, now: Date) {
  try {
    await pruneOldBankEvents(admin, userId, now);
  } catch (error) {
    console.error("Could not prune old bank events", describeError(error));
  }
}

// El store del usuario saneado como lo lee el cron (puede venir de un build
// antiguo o estar roto). null si no hay o no se puede leer.
async function loadStore(
  admin: AppSupabaseClient,
  userId: UUID,
  now: Date,
): Promise<ExpenseStore | null> {
  try {
    const { data, error } = await admin
      .from("app_stores")
      .select("store")
      .eq("user_id", userId)
      .maybeSingle();
    if (error) throw error;
    return data ? toReminderStore(data.store, now) : null;
  } catch (error) {
    console.error("Could not load a store for a bank event", describeError(error));
    return null;
  }
}

// Avisa (una sola vez por movimiento) si la cuenta de recibos ya no llega.
async function sendBankAlert({
  admin,
  userId,
  store,
  event,
  threshold,
  now,
}: {
  admin: AppSupabaseClient;
  userId: UUID;
  store: ExpenseStore;
  event: BankEvent;
  threshold: number;
  now: Date;
}) {
  if (event.direction !== "out" || !configureWebPush()) return;
  const events = await listBankEvents(admin, userId, {
    now,
    days: ALERT_EVENT_DAYS,
    limit: ALERT_EVENT_LIMIT,
  });
  const alert = evaluateBankAlert({ store, event, events, threshold, now });
  if (!alert) return;

  const { data: subscriptions, error } = await admin
    .from("push_subscriptions")
    .select("*")
    .eq("user_id", userId);
  if (error) throw error;
  const devices =
    groupDeliverablePushSubscriptions<PushSubscriptionRow>(subscriptions ?? []).byUser.get(userId) ??
    [];
  if (!devices.length) return;

  const ref = { userId, reminderKey: event.id, kind: BANK_ALERT_KIND };
  const claimToken = await claimReminderDelivery(admin, ref);
  if (!claimToken) return;
  let delivered = false;
  try {
    const deliveries = await deliverToDevices(admin, devices, buildBankAlertPayload(alert, event), {
      ttlSeconds: BANK_ALERT_TTL_SECONDS,
      now,
    });
    delivered = deliveries.some((delivery) => delivery.outcome === "accepted");
  } finally {
    await (delivered ? markReminderDelivered : releaseReminderDelivery)(admin, ref, claimToken);
  }
}
