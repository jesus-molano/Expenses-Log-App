import { NextResponse } from "next/server";
import { toDatabaseUuid, type AppSupabaseClient, type UUID } from "@/data/supabase/database.types";
import { createClient } from "@/utils/supabase/server";

export const NO_STORE_HEADERS = { "Cache-Control": "no-store" };

export function noStoreJson(body: unknown, status = 200) {
  return NextResponse.json(body, { status, headers: NO_STORE_HEADERS });
}

// Sesión de la app para las rutas de Ajustes y Cuentas. Sin Supabase (modo
// local) responde 503 AUTH_NOT_CONFIGURED; sin sesión, 401 UNAUTHENTICATED.
export async function authenticateBankRoute(): Promise<
  { supabase: AppSupabaseClient; userId: UUID } | { response: NextResponse }
> {
  const supabase = await createClient();
  if (!supabase) return { response: noStoreJson({ code: "AUTH_NOT_CONFIGURED" }, 503) };

  const {
    data: { user },
    error,
  } = await supabase.auth.getUser();
  if (error || !user) return { response: noStoreJson({ code: "UNAUTHENTICATED" }, 401) };

  return { supabase, userId: toDatabaseUuid(user.id) };
}
