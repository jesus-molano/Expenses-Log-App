import webpush from "web-push";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { hashBankIngestToken } from "@/data/bank/bank-ingest-tokens";
import { createSupabaseServiceClient } from "@/data/supabase/admin-client";
import { emptyStore } from "@/domain/seed";
import type { ExpenseStore, ExpenseTemplate } from "@/domain/types";
import { MAX_BODY_BYTES, POST } from "./route";
import { fakeSupabase, type FakeTables } from "./test-supabase";

vi.mock("web-push", () => ({
  default: {
    setVapidDetails: vi.fn(),
    sendNotification: vi.fn().mockResolvedValue(undefined),
  },
}));

vi.mock("@/data/supabase/admin-client", () => ({
  createSupabaseServiceClient: vi.fn(),
}));

const USER = "00000000-0000-4000-8000-000000000001";
const TOKEN = "A".repeat(43);
const ENDPOINT = "https://fcm.googleapis.com/fcm/send/device";
// Jueves 10 de diciembre de 2026, 12:00 en Canarias.
const NOW = new Date("2026-12-10T12:00:00.000Z");
const at = "2026-11-01T10:00:00.000Z";

function template(id: string, name: string, amount: number, dueDay: number): ExpenseTemplate {
  return {
    id,
    userId: USER,
    name,
    description: "",
    amount,
    currency: "EUR",
    categoryId: "cat",
    startDate: "2026-12-01",
    dueDay,
    recurrence: { frequency: "monthly" },
    active: true,
    createdAt: at,
    updatedAt: at,
  };
}

// Sabadell (recibos) tenía 210 € ayer y quedan 200 € de recibos: la luz (60
// €, el 12) y el alquiler (140 €, el 20).
function userStore(): ExpenseStore {
  return {
    ...emptyStore,
    templates: [template("power", "Luz", 60, 12), template("rent", "Alquiler", 140, 20)],
    finance: {
      ...emptyStore.finance,
      balanceAccounts: {
        sabadell: {
          name: "Sabadell",
          role: "bills",
          order: 0,
          bankSource: "sabadell",
          createdAt: at,
          updatedAt: at,
        },
      },
      accountCheckins: { "sabadell:2026-12-09": { amount: 210, updatedAt: at } },
    },
  };
}

function tables(overrides: Partial<FakeTables> = {}): Partial<FakeTables> {
  return {
    bank_ingest_tokens: [
      {
        user_id: USER,
        token_hash: hashBankIngestToken(TOKEN),
        created_at: at,
        last_used_at: null,
        alert_threshold: 0,
        alerts_enabled: true,
      },
    ],
    app_stores: [{ user_id: USER, store: userStore() }],
    push_subscriptions: [
      {
        user_id: USER,
        endpoint: ENDPOINT,
        p256dh: "key",
        auth: "auth",
        updated_at: at,
        failure_count: 0,
      },
    ],
    ...overrides,
  };
}

function setup(overrides: Partial<FakeTables> = {}) {
  const supabase = fakeSupabase(tables(overrides));
  vi.mocked(createSupabaseServiceClient).mockReturnValue(supabase.client);
  return supabase;
}

const SABADELL_PURCHASE = {
  app: "Sabadell",
  package: "net.inverline.bancosabadell.officelocator.android",
  title: "Compra con tarjeta",
  text: "Compra de 12,00 € en MERCADONA con tu tarjeta *4321",
  postedAt: "2026-12-10T11:59:30.000Z",
};

function post(body: unknown, { token = TOKEN, headers = {} as Record<string, string> } = {}) {
  return POST(
    new Request("http://localhost/api/bank-notifications", {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        ...(token === null ? {} : { Authorization: `Bearer ${token}` }),
        ...headers,
      },
      body: typeof body === "string" ? body : JSON.stringify(body),
    }),
  );
}

function sentPayloads() {
  return vi
    .mocked(webpush.sendNotification)
    .mock.calls.map(([, payload]) => JSON.parse(String(payload)));
}

beforeEach(() => {
  vi.useFakeTimers({ toFake: ["Date"] });
  vi.setSystemTime(NOW);
  vi.stubEnv("VAPID_PUBLIC_KEY", "public");
  vi.stubEnv("VAPID_PRIVATE_KEY", "private");
});

afterEach(() => {
  vi.useRealTimers();
  vi.clearAllMocks();
  vi.unstubAllEnvs();
});

describe("POST /api/bank-notifications: auth and validation", () => {
  it.each([
    ["no header", null],
    ["a malformed token", "short"],
    ["an unknown token", "B".repeat(43)],
  ])("answers 401 with %s, without saying which", async (_label, token) => {
    const supabase = setup();
    const response = await post(SABADELL_PURCHASE, { token: token as string });

    expect(response.status).toBe(401);
    expect(await response.json()).toEqual({ code: "UNAUTHORIZED" });
    expect(supabase.db.bank_events).toHaveLength(0);
  });

  it("does not accept the token in the query string", async () => {
    setup();
    const response = await POST(
      new Request(`http://localhost/api/bank-notifications?token=${TOKEN}`, {
        method: "POST",
        body: JSON.stringify(SABADELL_PURCHASE),
      }),
    );
    expect(response.status).toBe(401);
  });

  it("answers 503 without the service role", async () => {
    vi.mocked(createSupabaseServiceClient).mockReturnValue(null);
    expect((await post(SABADELL_PURCHASE)).status).toBe(503);
  });

  it("rejects bodies over 4 KB with 413", async () => {
    const supabase = setup();
    const big = { ...SABADELL_PURCHASE, title: "x".repeat(MAX_BODY_BYTES) };
    expect((await post(big)).status).toBe(413);
    expect(
      (await post(SABADELL_PURCHASE, { headers: { "Content-Length": "5000" } })).status,
    ).toBe(413);
    expect(supabase.db.bank_events).toHaveLength(0);
  });

  it("rejects invalid bodies with 400", async () => {
    setup();
    expect((await post("{not json")).status).toBe(400);
    expect((await post({ title: "Compra" })).status).toBe(400);
    expect((await post({ ...SABADELL_PURCHASE, text: "x".repeat(1001) })).status).toBe(400);
    expect((await post({ ...SABADELL_PURCHASE, app: 7 })).status).toBe(400);
  });

  it("never logs the token or the body", async () => {
    const error = vi.spyOn(console, "error").mockImplementation(() => undefined);
    const supabase = fakeSupabase(tables(), { failOn: (query) => query.op === "upsert" });
    vi.mocked(createSupabaseServiceClient).mockReturnValue(supabase.client);

    expect((await post(SABADELL_PURCHASE)).status).toBe(500);
    const logged = JSON.stringify(error.mock.calls);
    expect(logged).not.toContain(TOKEN);
    expect(logged).not.toContain("MERCADONA");
    error.mockRestore();
  });
});

describe("POST /api/bank-notifications: storing", () => {
  it("stores what it read, never the raw text, and records the last use", async () => {
    const supabase = setup();
    const response = await post(SABADELL_PURCHASE);

    expect(response.status).toBe(200);
    expect(await response.json()).toEqual({ stored: true, status: "new" });
    expect(supabase.db.bank_events).toHaveLength(1);
    const [row] = supabase.db.bank_events;
    expect(row).toMatchObject({
      user_id: USER,
      bank: "sabadell",
      kind: "purchase",
      direction: "out",
      amount: 12,
      merchant: "MERCADONA",
      card_last4: "4321",
      occurred_at: "2026-12-10T11:59:30.000Z",
      status: "new",
      account_id: "sabadell",
    });
    expect(Object.values(row)).not.toContain(SABADELL_PURCHASE.text);
    expect(row.summary).toMatch(/^Compra 12,00\s€ · MERCADONA$/);
    expect(supabase.db.bank_ingest_tokens[0].last_used_at).toBe(NOW.toISOString());
  });

  it("answers duplicate for the same notification fired twice", async () => {
    const supabase = setup();
    await post(SABADELL_PURCHASE);
    const again = await post(SABADELL_PURCHASE);

    expect(await again.json()).toEqual({ duplicate: true });
    expect(supabase.db.bank_events).toHaveLength(1);
  });

  it("answers duplicate when the second firing lands in the next minute", async () => {
    const supabase = setup();
    const withoutPostedAt = { ...SABADELL_PURCHASE, postedAt: undefined };
    vi.setSystemTime(new Date("2026-12-10T11:59:59.500Z"));
    await post(withoutPostedAt);
    vi.setSystemTime(new Date("2026-12-10T12:00:00.400Z"));
    const again = await post(withoutPostedAt);

    expect(await again.json()).toEqual({ duplicate: true });
    expect(supabase.db.bank_events).toHaveLength(1);
  });

  it("reads a body whose texts carry raw line breaks", async () => {
    const supabase = setup();
    // Lo que manda MacroDroid si pega en el JSON un texto de varias líneas.
    const raw = `{"app":"Sabadell","title":"Compra","text":"Compra de 12,00 € en MERCADONA\ncon tu tarjeta *4321"}`;
    const response = await post(raw);

    expect(await response.json()).toEqual({ stored: true, status: "new" });
    expect(supabase.db.bank_events[0]).toMatchObject({ amount: 12, merchant: "MERCADONA" });
  });

  it("ignores one-time codes without storing anything", async () => {
    const supabase = setup();
    const response = await post({
      ...SABADELL_PURCHASE,
      text: "Tu código para la compra de 12,00 € en AMAZON es 482913",
    });

    expect(await response.json()).toEqual({ ignored: true, reason: "security" });
    expect(supabase.db.bank_events).toHaveLength(0);
    expect(webpush.sendNotification).not.toHaveBeenCalled();
  });

  it("leaves for review what no account can take", async () => {
    const supabase = setup();
    const response = await post({ ...SABADELL_PURCHASE, app: "BBVA", package: "com.bbva.bbvacontigo" });

    expect(await response.json()).toEqual({ stored: true, status: "needs_review" });
    expect(supabase.db.bank_events[0]).toMatchObject({ status: "needs_review", account_id: null });
  });

  it("answers 429 after 60 notifications in an hour", async () => {
    const recent = Array.from({ length: 60 }, (_, index) => ({
      id: `recent-${index}`,
      user_id: USER,
      dedupe_key: `k${index}`,
      created_at: new Date(NOW.getTime() - 10 * 60 * 1000).toISOString(),
      occurred_at: NOW.toISOString(),
    }));
    const supabase = setup({ bank_events: recent });

    const response = await post(SABADELL_PURCHASE);
    expect(response.status).toBe(429);
    expect(supabase.db.bank_events).toHaveLength(60);
  });

  it("deletes the user's events older than 180 days", async () => {
    const supabase = setup({
      bank_events: [
        { id: "old", user_id: USER, dedupe_key: "old", occurred_at: "2026-06-01T10:00:00.000Z", created_at: "2026-06-01T10:00:00.000Z" },
        { id: "recent", user_id: USER, dedupe_key: "recent", occurred_at: "2026-11-01T10:00:00.000Z", created_at: "2026-11-01T10:00:00.000Z" },
      ],
    });
    await post(SABADELL_PURCHASE);
    expect(supabase.db.bank_events.map((row) => row.id)).not.toContain("old");
    expect(supabase.db.bank_events.map((row) => row.id)).toContain("recent");
  });

  it("reads a test notification without storing it", async () => {
    const supabase = setup();
    const response = await post({ ...SABADELL_PURCHASE, dryRun: true });

    expect(await response.json()).toMatchObject({
      dryRun: true,
      parsed: { bank: "sabadell", kind: "purchase", amount: 12, merchant: "MERCADONA" },
    });
    expect(supabase.db.bank_events).toHaveLength(0);
    expect(supabase.db.bank_ingest_tokens[0].last_used_at).toBeNull();
  });
});

describe("POST /api/bank-notifications: bills account alert", () => {
  it("warns when the bills account no longer covers what is pending", async () => {
    const supabase = setup();
    const response = await post(SABADELL_PURCHASE);

    expect(await response.json()).toEqual({ stored: true, status: "new" });
    const [payload] = sentPayloads();
    expect(payload).toMatchObject({ url: "/accounts", lang: "es" });
    expect(payload.title).toMatch(/^Compra 12,00\s€ · MERCADONA$/);
    expect(payload.body).toMatch(
      /^Sabadell: te quedan unos 198,00\s€ y faltan 200,00\s€ de recibos \(te faltan 2,00\s€\)$/,
    );
    expect(vi.mocked(webpush.sendNotification).mock.calls[0][2]).toMatchObject({ TTL: 6 * 60 * 60 });
    // Una sola vez por movimiento, con su propio tipo de entrega.
    expect(supabase.rpc).toHaveBeenCalledWith(
      "claim_push_reminder_delivery",
      expect.objectContaining({ p_kind: "bank_alert", p_user_id: USER }),
    );
  });

  it("warns below the chosen margin and says how much is left", async () => {
    setup({
      bank_ingest_tokens: [
        {
          user_id: USER,
          token_hash: hashBankIngestToken(TOKEN),
          created_at: at,
          last_used_at: null,
          alert_threshold: 50,
          alerts_enabled: true,
        },
      ],
    });
    await post({ ...SABADELL_PURCHASE, text: "Compra de 2,00 € en KIOSKO" });
    expect(sentPayloads()[0].body).toMatch(/solo te sobran 8,00\s€/);
  });

  it("does not warn while the account still covers the bills", async () => {
    setup();
    await post({ ...SABADELL_PURCHASE, text: "Compra de 5,00 € en KIOSKO" });
    expect(webpush.sendNotification).not.toHaveBeenCalled();
  });

  it("does not warn for a charge that is an expected bill", async () => {
    setup();
    const response = await post({
      ...SABADELL_PURCHASE,
      title: "Recibo",
      text: "Recibo de LUZ ENDESA por 60,00 EUR",
    });
    expect(await response.json()).toEqual({ stored: true, status: "new" });
    expect(webpush.sendNotification).not.toHaveBeenCalled();
  });

  it("does not warn when alerts are off or for income", async () => {
    setup({
      bank_ingest_tokens: [
        {
          user_id: USER,
          token_hash: hashBankIngestToken(TOKEN),
          created_at: at,
          last_used_at: null,
          alert_threshold: 0,
          alerts_enabled: false,
        },
      ],
    });
    await post(SABADELL_PURCHASE);
    expect(webpush.sendNotification).not.toHaveBeenCalled();

    setup();
    await post({ ...SABADELL_PURCHASE, text: "Has recibido una transferencia de 12,00 € de Ana" });
    expect(webpush.sendNotification).not.toHaveBeenCalled();
  });

  it("still answers stored when the alert fails", async () => {
    const error = vi.spyOn(console, "error").mockImplementation(() => undefined);
    vi.mocked(webpush.sendNotification).mockRejectedValueOnce(
      Object.assign(new Error("gone"), { statusCode: 500 }),
    );
    setup();
    const response = await post(SABADELL_PURCHASE);
    expect(response.status).toBe(200);
    expect(await response.json()).toEqual({ stored: true, status: "new" });

    const broken = fakeSupabase(tables(), {
      failOn: (query) => query.table === "push_subscriptions",
    });
    vi.mocked(createSupabaseServiceClient).mockReturnValue(broken.client);
    const second = await post({ ...SABADELL_PURCHASE, text: "Compra de 13,00 € en BAR" });
    expect(await second.json()).toEqual({ stored: true, status: "new" });
    error.mockRestore();
  });
});
