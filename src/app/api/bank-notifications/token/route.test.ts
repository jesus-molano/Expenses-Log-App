import type { User } from "@supabase/supabase-js";
import { afterEach, describe, expect, it, vi } from "vitest";
import { hashBankIngestToken } from "@/data/bank/bank-ingest-tokens";
import { createSupabaseServiceClient } from "@/data/supabase/admin-client";
import type { AppSupabaseClient } from "@/data/supabase/database.types";
import { createClient } from "@/utils/supabase/server";
import { fakeSupabase, type FakeTables } from "../test-supabase";
import { DELETE, GET, PATCH, POST } from "./route";

vi.mock("@/utils/supabase/server", () => ({ createClient: vi.fn() }));
vi.mock("@/data/supabase/admin-client", () => ({ createSupabaseServiceClient: vi.fn() }));

const USER = "00000000-0000-4000-8000-000000000001";
const at = "2026-12-01T10:00:00.000Z";

// Una sola base de datos para la sesión del usuario y para la service role.
function setup(tables: Partial<FakeTables> = {}, user: User | null = { id: USER } as User) {
  const supabase = fakeSupabase(tables);
  vi.mocked(createClient).mockResolvedValue({
    ...supabase.client,
    from: supabase.client.from,
    auth: { getUser: vi.fn().mockResolvedValue({ data: { user }, error: null }) },
  } as unknown as AppSupabaseClient);
  vi.mocked(createSupabaseServiceClient).mockReturnValue(supabase.client);
  return supabase;
}

function patch(body: unknown) {
  return PATCH(
    new Request("http://localhost/api/bank-notifications/token", {
      method: "PATCH",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
    }),
  );
}

afterEach(() => {
  vi.clearAllMocks();
});

describe("/api/bank-notifications/token", () => {
  it("explains that local mode needs signing in", async () => {
    vi.mocked(createClient).mockResolvedValue(null);
    const response = await GET();
    expect(response.status).toBe(503);
    expect(await response.json()).toEqual({ code: "AUTH_NOT_CONFIGURED" });
  });

  it("rejects requests without a session", async () => {
    setup({}, null);
    for (const handler of [GET, POST, DELETE]) {
      expect((await handler()).status).toBe(401);
    }
    expect((await patch({ alertsEnabled: false })).status).toBe(401);
  });

  it("reports an inactive token without a row", async () => {
    setup();
    const response = await GET();
    expect(await response.json()).toEqual({
      active: false,
      createdAt: null,
      lastUsedAt: null,
      alertsEnabled: true,
      alertThreshold: 0,
    });
    expect(response.headers.get("Cache-Control")).toBe("no-store");
  });

  it("creates a token, returns it once and stores only its hash", async () => {
    const supabase = setup();
    const response = await POST();
    const body = await response.json();

    expect(body.token).toMatch(/^[A-Za-z0-9_-]{43}$/);
    expect(body).toMatchObject({ active: true, alertsEnabled: true, alertThreshold: 0 });
    expect(supabase.db.bank_ingest_tokens).toHaveLength(1);
    expect(supabase.db.bank_ingest_tokens[0].token_hash).toBe(hashBankIngestToken(body.token));
    expect(JSON.stringify(supabase.db.bank_ingest_tokens)).not.toContain(body.token);

    const status = await (await GET()).json();
    expect(status).toMatchObject({ active: true, lastUsedAt: null });
    expect(JSON.stringify(status)).not.toContain(body.token);
    expect(status).not.toHaveProperty("token");
  });

  it("rotates the token and keeps the alert settings", async () => {
    const supabase = setup({
      bank_ingest_tokens: [
        {
          user_id: USER,
          token_hash: "0".repeat(64),
          created_at: at,
          last_used_at: at,
          alert_threshold: 25,
          alerts_enabled: false,
        },
      ],
    });
    const body = await (await POST()).json();

    expect(supabase.db.bank_ingest_tokens).toHaveLength(1);
    expect(supabase.db.bank_ingest_tokens[0]).toMatchObject({
      token_hash: hashBankIngestToken(body.token),
      last_used_at: null,
      alert_threshold: 25,
      alerts_enabled: false,
    });
  });

  it("needs the service role to create a token", async () => {
    setup();
    vi.mocked(createSupabaseServiceClient).mockReturnValue(null);
    expect((await POST()).status).toBe(503);
  });

  it("updates the alert and its margin between 0 and 10000", async () => {
    setup({
      bank_ingest_tokens: [
        { user_id: USER, token_hash: "0".repeat(64), created_at: at, last_used_at: null, alert_threshold: 0, alerts_enabled: true },
      ],
    });

    expect(await (await patch({ alertsEnabled: false, alertThreshold: 25.555 })).json()).toMatchObject({
      alertsEnabled: false,
      alertThreshold: 25.56,
    });
    expect((await patch({ alertThreshold: -1 })).status).toBe(400);
    expect((await patch({ alertThreshold: 10001 })).status).toBe(400);
    expect((await patch({})).status).toBe(400);
  });

  it("answers 404 when updating without a token", async () => {
    setup();
    expect((await patch({ alertsEnabled: false })).status).toBe(404);
  });

  it("revokes the token", async () => {
    const supabase = setup({
      bank_ingest_tokens: [
        { user_id: USER, token_hash: "0".repeat(64), created_at: at, last_used_at: null, alert_threshold: 0, alerts_enabled: true },
      ],
    });
    const response = await DELETE();
    expect(await response.json()).toMatchObject({ active: false });
    expect(supabase.db.bank_ingest_tokens).toHaveLength(0);
  });
});
