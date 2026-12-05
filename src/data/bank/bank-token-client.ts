import type { BankNotificationParse } from "@/domain/bank-notifications";

const TOKEN_URL = "/api/bank-notifications/token";
export const BANK_NOTIFICATIONS_PATH = "/api/bank-notifications";

export type BankTokenStatus = {
  active: boolean;
  createdAt: string | null;
  lastUsedAt: string | null;
  alertsEnabled: boolean;
  alertThreshold: number;
};

export class BankTokenApiError extends Error {
  constructor(
    public readonly code: string,
    public readonly status: number,
  ) {
    super(code);
    this.name = "BankTokenApiError";
  }
}

async function readJson(response: Response) {
  const payload = (await response.json().catch(() => ({}))) as Record<string, unknown>;
  if (!response.ok) {
    throw new BankTokenApiError(
      typeof payload.code === "string" ? payload.code : "BANK_REQUEST_FAILED",
      response.status,
    );
  }
  return payload;
}

function toStatus(payload: Record<string, unknown>): BankTokenStatus {
  const threshold = Number(payload.alertThreshold);
  return {
    active: payload.active === true,
    createdAt: typeof payload.createdAt === "string" ? payload.createdAt : null,
    lastUsedAt: typeof payload.lastUsedAt === "string" ? payload.lastUsedAt : null,
    alertsEnabled: payload.alertsEnabled !== false,
    alertThreshold: Number.isFinite(threshold) ? threshold : 0,
  };
}

export async function fetchBankTokenStatus(): Promise<BankTokenStatus> {
  return toStatus(await readJson(await fetch(TOKEN_URL, { cache: "no-store" })));
}

// Crea o rota el token. El token en claro solo llega aquí.
export async function createBankToken(): Promise<BankTokenStatus & { token: string }> {
  const payload = await readJson(await fetch(TOKEN_URL, { method: "POST" }));
  if (typeof payload.token !== "string") throw new BankTokenApiError("BANK_TOKEN_SAVE_FAILED", 500);
  return { ...toStatus(payload), token: payload.token };
}

export async function revokeBankToken(): Promise<BankTokenStatus> {
  return toStatus(await readJson(await fetch(TOKEN_URL, { method: "DELETE" })));
}

export async function updateBankAlerts(changes: {
  alertsEnabled?: boolean;
  alertThreshold?: number;
}): Promise<BankTokenStatus> {
  return toStatus(
    await readJson(
      await fetch(TOKEN_URL, {
        method: "PATCH",
        headers: { "Content-Type": "application/json" },
        body: JSON.stringify(changes),
      }),
    ),
  );
}

// Notificación de ejemplo para "Probar".
export const SAMPLE_BANK_NOTIFICATION = {
  app: "Sabadell",
  title: "Compra con tarjeta",
  text: "Compra de 12,00 € en PRUEBA MACRODROID con tu tarjeta *0000. Saldo disponible: 198,00 €",
};

// "Probar": manda la notificación de ejemplo a la misma ruta que MacroDroid,
// con el token recién creado, sin guardarla.
export async function testBankNotification(token: string): Promise<BankNotificationParse> {
  const payload = await readJson(
    await fetch(BANK_NOTIFICATIONS_PATH, {
      method: "POST",
      headers: { "Content-Type": "application/json", Authorization: `Bearer ${token}` },
      body: JSON.stringify({ ...SAMPLE_BANK_NOTIFICATION, dryRun: true }),
    }),
  );
  if (payload.ignored === true && typeof payload.reason === "string") {
    return { ignored: payload.reason } as BankNotificationParse;
  }
  return payload.parsed as BankNotificationParse;
}
