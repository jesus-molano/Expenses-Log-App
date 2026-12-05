import { act, renderHook, waitFor } from "@testing-library/react";
import { afterEach, describe, expect, it, vi } from "vitest";
import { useBankNotificationSettings } from "./use-bank-notification-settings";

const TOKEN = "t".repeat(43);
const INACTIVE = {
  active: false,
  createdAt: null,
  lastUsedAt: null,
  alertsEnabled: true,
  alertThreshold: 0,
};
const ACTIVE = { ...INACTIVE, active: true, createdAt: "2026-12-10T10:00:00.000Z" };

type Call = { url: string; method: string; headers: Record<string, string>; body: unknown };

function mockServer(handler: (call: Call) => { status: number; body: unknown }) {
  const calls: Call[] = [];
  vi.stubGlobal(
    "fetch",
    vi.fn(async (url: string, init?: RequestInit) => {
      const call = {
        url,
        method: init?.method ?? "GET",
        headers: (init?.headers ?? {}) as Record<string, string>,
        body: init?.body ? JSON.parse(String(init.body)) : undefined,
      };
      calls.push(call);
      const { status, body } = handler(call);
      return new Response(JSON.stringify(body), { status });
    }),
  );
  return calls;
}

afterEach(() => {
  vi.unstubAllGlobals();
});

describe("useBankNotificationSettings", () => {
  it("explains when signing in is needed or the server has no Supabase", async () => {
    mockServer(() => ({ status: 401, body: { code: "UNAUTHENTICATED" } }));
    const signedOut = renderHook(() => useBankNotificationSettings("es"));
    await waitFor(() => expect(signedOut.result.current.state).toBe("signed-out"));

    mockServer(() => ({ status: 503, body: { code: "AUTH_NOT_CONFIGURED" } }));
    const local = renderHook(() => useBankNotificationSettings("es"));
    await waitFor(() => expect(local.result.current.state).toBe("unavailable"));
  });

  it("activates, shows the token once and tests it through the same route", async () => {
    const calls = mockServer((call) => {
      if (call.url === "/api/bank-notifications/token" && call.method === "GET") {
        return { status: 200, body: INACTIVE };
      }
      if (call.url === "/api/bank-notifications/token" && call.method === "POST") {
        return { status: 200, body: { ...ACTIVE, token: TOKEN } };
      }
      return {
        status: 200,
        body: {
          dryRun: true,
          parsed: { bank: "sabadell", kind: "purchase", direction: "out", amount: 12, merchant: "PRUEBA MACRODROID" },
        },
      };
    });
    const { result } = renderHook(() => useBankNotificationSettings("es"));
    await waitFor(() => expect(result.current.state).toBe("ready"));
    expect(result.current.status?.active).toBe(false);

    await act(() => result.current.activate());
    expect(result.current.token).toBe(TOKEN);
    expect(result.current.status?.active).toBe(true);

    await act(() => result.current.test());
    const testCall = calls.at(-1)!;
    expect(testCall).toMatchObject({
      url: "/api/bank-notifications",
      method: "POST",
      headers: { Authorization: `Bearer ${TOKEN}` },
      body: { dryRun: true, app: "Sabadell" },
    });
    expect(result.current.testResult).toEqual({
      tone: "success",
      message: expect.stringMatching(/^Prueba correcta\. Leído: Compra 12,00\s€ · PRUEBA MACRODROID · Sabadell · sale dinero\.$/),
    });

    act(() => result.current.forgetToken());
    expect(result.current.token).toBeNull();
  });

  it("needs the token that was just shown to test", async () => {
    mockServer(() => ({ status: 200, body: ACTIVE }));
    const { result } = renderHook(() => useBankNotificationSettings("es"));
    await waitFor(() => expect(result.current.state).toBe("ready"));

    await act(() => result.current.test());
    expect(result.current.testResult?.message).toMatch(/crea uno nuevo/);
  });

  it("says why a test notification would be ignored", async () => {
    mockServer((call) =>
      call.method === "POST" && call.url === "/api/bank-notifications"
        ? { status: 200, body: { dryRun: true, ignored: true, reason: "security" } }
        : call.method === "POST"
          ? { status: 200, body: { ...ACTIVE, token: TOKEN } }
          : { status: 200, body: INACTIVE },
    );
    const { result } = renderHook(() => useBankNotificationSettings("en"));
    await waitFor(() => expect(result.current.state).toBe("ready"));
    await act(() => result.current.activate());
    await act(() => result.current.test());
    expect(result.current.testResult?.message).toBe(
      "Test received, but it wouldn't be saved: it's a code or a security notice.",
    );
  });

  it("revokes the token", async () => {
    const calls = mockServer((call) =>
      call.method === "DELETE"
        ? { status: 200, body: INACTIVE }
        : { status: 200, body: ACTIVE },
    );
    const { result } = renderHook(() => useBankNotificationSettings("es"));
    await waitFor(() => expect(result.current.status?.active).toBe(true));

    await act(() => result.current.revoke());
    expect(calls.some((call) => call.method === "DELETE")).toBe(true);
    expect(result.current.status?.active).toBe(false);
    expect(result.current.feedback).toEqual({
      tone: "success",
      message: "Notificaciones del banco desactivadas.",
    });
  });

  it("turns the alert on and off and saves a valid margin only", async () => {
    const calls = mockServer((call) =>
      call.method === "PATCH"
        ? { status: 200, body: { ...ACTIVE, ...(call.body as object) } }
        : { status: 200, body: ACTIVE },
    );
    const { result } = renderHook(() => useBankNotificationSettings("es"));
    await waitFor(() => expect(result.current.state).toBe("ready"));

    await act(() => result.current.setAlertsEnabled(false));
    expect(calls.at(-1)).toMatchObject({ method: "PATCH", body: { alertsEnabled: false } });
    expect(result.current.status?.alertsEnabled).toBe(false);

    act(() => result.current.setThresholdText("20000"));
    expect(result.current.thresholdValid).toBe(false);
    const before = calls.length;
    await act(() => result.current.saveThreshold());
    expect(calls).toHaveLength(before);
    expect(result.current.feedback?.tone).toBe("error");

    act(() => result.current.setThresholdText("25,50"));
    await act(() => result.current.saveThreshold());
    expect(calls.at(-1)).toMatchObject({ method: "PATCH", body: { alertThreshold: 25.5 } });
    expect(result.current.thresholdText).toBe("25,5");
    expect(result.current.feedback).toEqual({ tone: "success", message: "Guardado." });
  });
});
