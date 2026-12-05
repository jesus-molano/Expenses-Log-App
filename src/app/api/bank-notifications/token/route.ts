import { z } from "zod";
import {
  BANK_ALERT_THRESHOLD_MAX,
  createBankIngestToken,
  deleteBankIngestToken,
  INACTIVE_BANK_INGEST_STATUS,
  readBankIngestStatus,
  saveBankIngestToken,
  updateBankAlertSettings,
} from "@/data/bank/bank-ingest-tokens";
import { authenticateBankRoute, noStoreJson } from "@/app/api/bank-notifications/route-auth";
import { createSupabaseServiceClient } from "@/data/supabase/admin-client";
import { describeError } from "@/shared/describe-error";

export const dynamic = "force-dynamic";
export const runtime = "nodejs";

const settingsSchema = z
  .object({
    alertsEnabled: z.boolean().optional(),
    alertThreshold: z.number().min(0).max(BANK_ALERT_THRESHOLD_MAX).optional(),
  })
  .refine(
    (value) => value.alertsEnabled !== undefined || value.alertThreshold !== undefined,
    "Nothing to update",
  );

function notConfigured() {
  return noStoreJson({ code: "BANK_NOTIFICATIONS_NOT_CONFIGURED" }, 503);
}

// Estado del token del usuario: nunca el token ni su hash.
export async function GET() {
  const auth = await authenticateBankRoute();
  if ("response" in auth) return auth.response;
  try {
    return noStoreJson(await readBankIngestStatus(auth.supabase, auth.userId));
  } catch (error) {
    console.error("Could not read the bank token status", describeError(error));
    return noStoreJson({ code: "BANK_TOKEN_STATUS_FAILED" }, 500);
  }
}

// Crea o rota el token: 32 bytes aleatorios en base64url. Se devuelve en
// claro solo aquí; se guarda su SHA-256 con la service role.
export async function POST() {
  const auth = await authenticateBankRoute();
  if ("response" in auth) return auth.response;
  const admin = createSupabaseServiceClient();
  if (!admin) return notConfigured();

  const token = createBankIngestToken();
  try {
    const status = await saveBankIngestToken(admin, auth.userId, token);
    return noStoreJson({ ...status, token });
  } catch (error) {
    console.error("Could not save a bank token", describeError(error));
    return noStoreJson({ code: "BANK_TOKEN_SAVE_FAILED" }, 500);
  }
}

// Aviso de la cuenta de recibos: activarlo y su margen (0-10.000 €).
export async function PATCH(request: Request) {
  const body = settingsSchema.safeParse(await request.json().catch(() => null));
  if (!body.success) return noStoreJson({ code: "INVALID_BODY" }, 400);

  const auth = await authenticateBankRoute();
  if ("response" in auth) return auth.response;
  const admin = createSupabaseServiceClient();
  if (!admin) return notConfigured();

  try {
    const status = await updateBankAlertSettings(admin, auth.userId, {
      alertsEnabled: body.data.alertsEnabled,
      alertThreshold:
        body.data.alertThreshold === undefined
          ? undefined
          : Math.round(body.data.alertThreshold * 100) / 100,
    });
    if (!status) return noStoreJson({ code: "BANK_TOKEN_NOT_FOUND" }, 404);
    return noStoreJson(status);
  } catch (error) {
    console.error("Could not update the bank alert settings", describeError(error));
    return noStoreJson({ code: "BANK_TOKEN_SAVE_FAILED" }, 500);
  }
}

// Revoca el token: MacroDroid deja de poder enviar al momento. Los
// movimientos guardados se quedan.
export async function DELETE() {
  const auth = await authenticateBankRoute();
  if ("response" in auth) return auth.response;
  try {
    await deleteBankIngestToken(auth.supabase, auth.userId);
    return noStoreJson(INACTIVE_BANK_INGEST_STATUS);
  } catch (error) {
    console.error("Could not delete a bank token", describeError(error));
    return noStoreJson({ code: "BANK_TOKEN_DELETE_FAILED" }, 500);
  }
}
