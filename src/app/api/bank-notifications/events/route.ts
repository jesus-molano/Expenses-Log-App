import { z } from "zod";
import { listBankEvents, updateBankEvent } from "@/data/bank/bank-events-store";
import { authenticateBankRoute, noStoreJson } from "@/app/api/bank-notifications/route-auth";
import { toDatabaseUuid } from "@/data/supabase/database.types";
import { BANK_EVENT_STATUSES } from "@/domain/bank-notifications";
import { describeError } from "@/shared/describe-error";

export const dynamic = "force-dynamic";
export const runtime = "nodejs";

const status = z.enum(BANK_EVENT_STATUSES);
const changeSchema = z
  .object({
    id: z.string().uuid(),
    status: status.optional(),
    accountId: z
      .string()
      .regex(/^[A-Za-z0-9_-]{1,80}$/)
      .nullable()
      .optional(),
    // Solo si el movimiento sigue en uno de estos estados (otro dispositivo
    // puede haberlo aplicado ya).
    fromStatuses: z.array(status).max(4).optional(),
  })
  .refine((value) => value.status !== undefined || value.accountId !== undefined, "Nothing to update");

// Movimientos del banco del usuario (los últimos 60 días, 200 como mucho),
// con su sesión: la RLS solo deja leer los propios.
export async function GET() {
  const auth = await authenticateBankRoute();
  if ("response" in auth) return auth.response;
  try {
    return noStoreJson({ events: await listBankEvents(auth.supabase, auth.userId) });
  } catch (error) {
    console.error("Could not list bank events", describeError(error));
    return noStoreJson({ code: "BANK_EVENTS_UNAVAILABLE" }, 500);
  }
}

// Cambia el estado o la cuenta de un movimiento propio. 409 si ya no estaba
// en el estado esperado (o no existe).
export async function PATCH(request: Request) {
  const body = changeSchema.safeParse(await request.json().catch(() => null));
  if (!body.success) return noStoreJson({ code: "INVALID_BODY" }, 400);

  const auth = await authenticateBankRoute();
  if ("response" in auth) return auth.response;
  try {
    const event = await updateBankEvent(
      auth.supabase,
      auth.userId,
      toDatabaseUuid(body.data.id),
      { status: body.data.status, accountId: body.data.accountId },
      body.data.fromStatuses,
    );
    if (!event) return noStoreJson({ code: "BANK_EVENT_NOT_CHANGED" }, 409);
    return noStoreJson({ event });
  } catch (error) {
    console.error("Could not update a bank event", describeError(error));
    return noStoreJson({ code: "BANK_EVENT_SAVE_FAILED" }, 500);
  }
}
