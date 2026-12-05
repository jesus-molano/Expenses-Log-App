import { act, renderHook, waitFor } from "@testing-library/react";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import {
  BANK_EVENTS_CACHE_KEY,
  readBankEventsCache,
  writeBankEventsCache,
} from "@/data/persistence/bank-events-cache";
import { writeSyncMeta } from "@/data/persistence/sync-meta-store";
import type { BankEvent } from "@/domain/bank-events";
import { emptyStore } from "@/domain/seed";
import type { ExpenseStore, ExpenseTemplate } from "@/domain/types";
import type { SyncStatus } from "@/stores/app/store-types";
import { useBankEventsController } from "./use-bank-events-controller";

const at = "2026-11-01T10:00:00.000Z";
const NOW = new Date("2026-12-10T12:00:00.000Z");
const OWNER = "00000000-0000-4000-8000-000000000001";

function template(id: string, name: string, amount: number, dueDay: number): ExpenseTemplate {
  return {
    id,
    userId: OWNER,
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

const store: ExpenseStore = {
  ...emptyStore,
  templates: [template("power", "Luz Endesa", 60, 11)],
  finance: {
    ...emptyStore.finance,
    balanceAccounts: {
      sabadell: { name: "Sabadell", role: "bills", order: 0, bankSource: "sabadell", createdAt: at, updatedAt: at },
    },
  },
};

function event(overrides: Partial<BankEvent> = {}): BankEvent {
  return {
    id: "00000000-0000-4000-8000-0000000000e1",
    bank: "sabadell",
    kind: "direct_debit",
    direction: "out",
    amount: 61.3,
    merchant: "ENDESA",
    cardLast4: null,
    reportedBalance: null,
    occurredAt: "2026-12-10T09:00:00.000Z",
    status: "new",
    summary: null,
    accountId: "sabadell",
    createdAt: "2026-12-10T09:00:01.000Z",
    ...overrides,
  };
}

type Route = (init?: RequestInit) => { status: number; body: unknown };

function mockFetch({ list, patch }: { list: Route; patch?: Route }) {
  const fetchMock = vi.fn(async (_url: string, init?: RequestInit) => {
    const handler = init?.method === "PATCH" ? patch : list;
    if (!handler) throw new TypeError("Failed to fetch");
    const { status, body } = handler(init);
    return new Response(JSON.stringify(body), { status });
  });
  vi.stubGlobal("fetch", fetchMock);
  return fetchMock;
}

function render(syncStatus: SyncStatus = "synced") {
  const payOccurrence = vi.fn();
  const togglePaid = vi.fn();
  const onAutoPaid = vi.fn();
  const hook = renderHook(
    ({ status }: { status: SyncStatus }) =>
      useBankEventsController({
        store,
        syncStatus: status,
        payOccurrence,
        togglePaid,
        onAutoPaid,
        now: () => NOW,
      }),
    { initialProps: { status: syncStatus } },
  );
  return { ...hook, payOccurrence, togglePaid, onAutoPaid };
}

beforeEach(() => {
  window.localStorage.clear();
  writeSyncMeta({ ownerId: OWNER, dirty: false });
});

afterEach(() => {
  vi.unstubAllGlobals();
  vi.clearAllMocks();
});

describe("useBankEventsController", () => {
  it("reads the events and keeps them on the device for its account", async () => {
    mockFetch({ list: () => ({ status: 200, body: { events: [event({ status: "applied" })] } }) });
    const { result } = render("local");

    await waitFor(() => expect(result.current.availability).toBe("available"));
    expect(result.current.events).toHaveLength(1);
    expect(readBankEventsCache(OWNER)).toHaveLength(1);
    expect(readBankEventsCache("someone-else")).toEqual([]);
  });

  it("shows the cached events while offline", async () => {
    writeBankEventsCache(OWNER, [event({ status: "applied" })]);
    mockFetch({
      list: () => {
        throw new TypeError("Failed to fetch");
      },
    });
    const { result } = render("local");

    await waitFor(() => expect(result.current.events).toHaveLength(1));
    expect(result.current.availability).toBe("unknown");
  });

  it("has no events when signed out or in local mode, and forgets the cache", async () => {
    writeBankEventsCache(OWNER, [event({ status: "applied" })]);
    mockFetch({ list: () => ({ status: 401, body: { code: "UNAUTHENTICATED" } }) });
    const { result } = render();

    await waitFor(() => expect(result.current.availability).toBe("signed-out"));
    expect(result.current.events).toEqual([]);
    expect(window.localStorage.getItem(BANK_EVENTS_CACHE_KEY)).toBeNull();

    mockFetch({ list: () => ({ status: 503, body: { code: "AUTH_NOT_CONFIGURED" } }) });
    await act(() => result.current.refresh());
    expect(result.current.availability).toBe("unavailable");
  });

  it("pays a matching bill once with the real amount and marks the event applied", async () => {
    const patches: unknown[] = [];
    mockFetch({
      list: () => ({ status: 200, body: { events: [event()] } }),
      patch: (init) => {
        patches.push(JSON.parse(String(init?.body)));
        return { status: 200, body: { event: event({ status: "applied" }) } };
      },
    });
    const { result, payOccurrence, onAutoPaid } = render();

    await waitFor(() => expect(payOccurrence).toHaveBeenCalledTimes(1));
    expect(payOccurrence.mock.calls[0][0]).toMatchObject({ id: "power:2026-12-11" });
    expect(payOccurrence.mock.calls[0][1]).toBe(61.3);
    expect(patches).toEqual([
      {
        id: event().id,
        status: "applied",
        accountId: "sabadell",
        fromStatuses: ["new"],
      },
    ]);
    expect(onAutoPaid).toHaveBeenCalledWith(
      expect.objectContaining({ occurrence: expect.objectContaining({ id: "power:2026-12-11" }) }),
    );
    await waitFor(() => expect(result.current.events[0].status).toBe("applied"));
  });

  it("does not pay when another device applied the event first", async () => {
    mockFetch({
      list: () => ({ status: 200, body: { events: [event()] } }),
      patch: () => ({ status: 409, body: { code: "BANK_EVENT_NOT_CHANGED" } }),
    });
    const { payOccurrence } = render();

    await waitFor(() =>
      expect(vi.mocked(fetch).mock.calls.some(([, init]) => init?.method === "PATCH")).toBe(true),
    );
    expect(payOccurrence).not.toHaveBeenCalled();
  });

  it("waits for the store to sync before applying anything", async () => {
    mockFetch({
      list: () => ({ status: 200, body: { events: [event()] } }),
      patch: () => ({ status: 200, body: { event: event({ status: "applied" }) } }),
    });
    const { result, payOccurrence, rerender } = render("local");

    await waitFor(() => expect(result.current.availability).toBe("available"));
    expect(payOccurrence).not.toHaveBeenCalled();
    rerender({ status: "synced" });
    await waitFor(() => expect(payOccurrence).toHaveBeenCalledTimes(1));
  });

  it("undoes a bill payment and leaves the event for review", async () => {
    mockFetch({
      list: () => ({ status: 200, body: { events: [event({ status: "applied" })] } }),
      patch: () => ({ status: 200, body: { event: event({ status: "needs_review" }) } }),
    });
    const { result, togglePaid } = render("local");
    await waitFor(() => expect(result.current.availability).toBe("available"));

    const occurrence = { id: "power:2026-12-11", status: "due" } as never;
    await act(() => result.current.undoBillPayment(result.current.events[0], occurrence));
    expect(togglePaid).toHaveBeenCalledWith({ id: "power:2026-12-11", status: "paid" });
    expect(result.current.events[0].status).toBe("needs_review");
  });
});
