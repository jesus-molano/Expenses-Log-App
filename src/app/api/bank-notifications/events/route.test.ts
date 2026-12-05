import type { User } from "@supabase/supabase-js";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import type { AppSupabaseClient } from "@/data/supabase/database.types";
import { createClient } from "@/utils/supabase/server";
import { fakeSupabase, type FakeTables } from "../test-supabase";
import { GET, PATCH } from "./route";

vi.mock("@/utils/supabase/server", () => ({ createClient: vi.fn() }));

const USER = "00000000-0000-4000-8000-000000000001";
const EVENT_ID = "00000000-0000-4000-8000-0000000000e1";
const NOW = new Date("2026-12-10T12:00:00.000Z");

function row(overrides: Record<string, unknown> = {}) {
  return {
    id: EVENT_ID,
    user_id: USER,
    dedupe_key: "k",
    bank: "sabadell",
    kind: "purchase",
    direction: "out",
    amount: 12,
    merchant: "MERCADONA",
    card_last4: null,
    reported_balance: null,
    occurred_at: "2026-12-09T10:00:00.000Z",
    status: "new",
    summary: "Compra 12,00 € · MERCADONA",
    account_id: null,
    created_at: "2026-12-09T10:00:01.000Z",
    ...overrides,
  };
}

function setup(tables: Partial<FakeTables> = {}, user: User | null = { id: USER } as User) {
  const supabase = fakeSupabase(tables);
  vi.mocked(createClient).mockResolvedValue({
    from: supabase.client.from,
    auth: { getUser: vi.fn().mockResolvedValue({ data: { user }, error: null }) },
  } as unknown as AppSupabaseClient);
  return supabase;
}

function patch(body: unknown) {
  return PATCH(
    new Request("http://localhost/api/bank-notifications/events", {
      method: "PATCH",
      headers: { "Content-Type": "application/json" },
      body: JSON.stringify(body),
    }),
  );
}

beforeEach(() => {
  vi.useFakeTimers({ toFake: ["Date"] });
  vi.setSystemTime(NOW);
});

afterEach(() => {
  vi.useRealTimers();
  vi.clearAllMocks();
});

describe("/api/bank-notifications/events", () => {
  it("lists the user's events of the last 60 days, newest first, without internal columns", async () => {
    setup({
      bank_events: [
        row(),
        row({ id: "00000000-0000-4000-8000-0000000000e2", occurred_at: "2026-12-10T09:00:00.000Z" }),
        row({ id: "00000000-0000-4000-8000-0000000000e3", occurred_at: "2026-09-01T09:00:00.000Z" }),
        row({ id: "00000000-0000-4000-8000-0000000000e4", user_id: "someone-else" }),
      ],
    });
    const { events } = await (await GET()).json();

    expect(events.map((event: { id: string }) => event.id)).toEqual([
      "00000000-0000-4000-8000-0000000000e2",
      EVENT_ID,
    ]);
    expect(events[1]).toEqual({
      id: EVENT_ID,
      bank: "sabadell",
      kind: "purchase",
      direction: "out",
      amount: 12,
      merchant: "MERCADONA",
      cardLast4: null,
      reportedBalance: null,
      occurredAt: "2026-12-09T10:00:00.000Z",
      status: "new",
      summary: "Compra 12,00 € · MERCADONA",
      accountId: null,
      createdAt: "2026-12-09T10:00:01.000Z",
    });
    expect(events[1]).not.toHaveProperty("dedupeKey");
  });

  it("answers 503 in local mode and 401 without a session", async () => {
    vi.mocked(createClient).mockResolvedValue(null);
    expect((await GET()).status).toBe(503);
    setup({}, null);
    expect((await GET()).status).toBe(401);
    expect((await patch({ id: EVENT_ID, status: "ignored" })).status).toBe(401);
  });

  it("changes the status and the account of an event", async () => {
    const supabase = setup({ bank_events: [row({ status: "needs_review" })] });
    const response = await patch({ id: EVENT_ID, status: "applied", accountId: "sabadell" });

    expect(await response.json()).toMatchObject({
      event: { id: EVENT_ID, status: "applied", accountId: "sabadell" },
    });
    expect(supabase.db.bank_events[0]).toMatchObject({ status: "applied", account_id: "sabadell" });
  });

  it("only applies an event once across devices", async () => {
    const supabase = setup({ bank_events: [row()] });
    expect((await patch({ id: EVENT_ID, status: "applied", fromStatuses: ["new"] })).status).toBe(200);
    const second = await patch({ id: EVENT_ID, status: "applied", fromStatuses: ["new"] });

    expect(second.status).toBe(409);
    expect(await second.json()).toEqual({ code: "BANK_EVENT_NOT_CHANGED" });
    expect(supabase.db.bank_events[0].status).toBe("applied");
  });

  it("rejects invalid changes", async () => {
    setup({ bank_events: [row()] });
    expect((await patch({ id: "nope", status: "applied" })).status).toBe(400);
    expect((await patch({ id: EVENT_ID, status: "deleted" })).status).toBe(400);
    expect((await patch({ id: EVENT_ID, accountId: "bad id" })).status).toBe(400);
    expect((await patch({ id: EVENT_ID })).status).toBe(400);
  });
});
