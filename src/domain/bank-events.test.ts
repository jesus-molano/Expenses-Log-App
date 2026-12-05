import { describe, expect, it } from "vitest";
import type { BalanceAccountView } from "./balance-accounts";
import {
  bankEventLocalDate,
  bankEventsSince,
  estimateAccountBalance,
  resolveBankEventAccount,
  type BankEvent,
} from "./bank-events";

const TZ = "Atlantic/Canary";

function bankEvent(overrides: Partial<BankEvent> = {}): BankEvent {
  return {
    id: "event-1",
    bank: "sabadell",
    kind: "purchase",
    direction: "out",
    amount: 12,
    merchant: "MERCADONA",
    cardLast4: null,
    reportedBalance: null,
    occurredAt: "2026-12-04T10:00:00.000Z",
    status: "new",
    summary: "Compra 12,00 € · MERCADONA",
    accountId: null,
    createdAt: "2026-12-04T10:00:01.000Z",
    ...overrides,
  };
}

function account(overrides: Partial<BalanceAccountView> & { id: string }): BalanceAccountView {
  return { name: "", role: "bills", order: 0, ...overrides };
}

describe("resolveBankEventAccount", () => {
  const sabadellBills = account({ id: "sabadell", bankSource: "sabadell", role: "bills" });
  const bbvaSpending = account({
    id: "bbva-day",
    bankSource: "bbva",
    role: "spending",
    cardLast4: "1234",
  });
  const bbvaBills = account({ id: "bbva-bills", bankSource: "bbva", role: "bills" });
  const savings = account({ id: "savings", role: "savings" });

  it("uses the account chosen by hand while it exists", () => {
    expect(
      resolveBankEventAccount(bankEvent({ accountId: "savings" }), [sabadellBills, savings]),
    ).toBe("savings");
    expect(resolveBankEventAccount(bankEvent({ accountId: "gone" }), [sabadellBills])).toBeNull();
  });

  it("prefers the account with that card", () => {
    expect(
      resolveBankEventAccount(bankEvent({ bank: "bbva", cardLast4: "1234", kind: "direct_debit" }), [
        bbvaSpending,
        bbvaBills,
      ]),
    ).toBe("bbva-day");
  });

  it("falls back to the single account of that bank", () => {
    expect(resolveBankEventAccount(bankEvent(), [sabadellBills, bbvaSpending])).toBe("sabadell");
    expect(
      resolveBankEventAccount(bankEvent({ cardLast4: "9999" }), [sabadellBills, bbvaSpending]),
    ).toBe("sabadell");
  });

  it("prefers the spending account for purchases and the bills account for direct debits", () => {
    const bbvaSpendingNoCard = { ...bbvaSpending, cardLast4: undefined };
    expect(
      resolveBankEventAccount(bankEvent({ bank: "bbva", kind: "purchase" }), [
        bbvaSpendingNoCard,
        bbvaBills,
      ]),
    ).toBe("bbva-day");
    expect(
      resolveBankEventAccount(bankEvent({ bank: "bbva", kind: "direct_debit" }), [
        bbvaSpendingNoCard,
        bbvaBills,
      ]),
    ).toBe("bbva-bills");
  });

  it("leaves it unassigned when nothing decides", () => {
    expect(
      resolveBankEventAccount(bankEvent({ bank: "bbva", kind: "bizum_in" }), [
        { ...bbvaSpending, cardLast4: undefined },
        bbvaBills,
      ]),
    ).toBeNull();
    expect(resolveBankEventAccount(bankEvent({ bank: "other" }), [sabadellBills])).toBeNull();
    expect(resolveBankEventAccount(bankEvent(), [])).toBeNull();
  });
});

describe("estimateAccountBalance", () => {
  const checkins = [
    { date: "2026-11-20", amount: 500 },
    { date: "2026-12-01", amount: 210 },
  ];

  it("subtracts what went out and adds what came in after the checkin day", () => {
    const estimate = estimateAccountBalance({
      checkins,
      timeZone: TZ,
      events: [
        // El mismo día del saldo ya está incluido en él.
        bankEvent({ id: "same-day", occurredAt: "2026-12-01T18:00:00Z", amount: 99 }),
        bankEvent({ id: "buy", occurredAt: "2026-12-04T10:00:00Z", amount: 12 }),
        bankEvent({
          id: "refund",
          kind: "income",
          direction: "in",
          occurredAt: "2026-12-04T12:00:00Z",
          amount: 2.5,
        }),
        bankEvent({ id: "ignored", status: "ignored", occurredAt: "2026-12-04T13:00:00Z", amount: 80 }),
        bankEvent({ id: "review", status: "needs_review", occurredAt: "2026-12-05T09:00:00Z", amount: 0.5 }),
      ],
    });
    expect(estimate).toMatchObject({
      amount: 200,
      base: { kind: "checkin", amount: 210, date: "2026-12-01" },
      estimated: true,
      asOf: "2026-12-05",
    });
    expect(estimate?.movements.map((event) => event.id)).toEqual(["buy", "refund", "review"]);
  });

  it("uses the end of the checkin day in the user's time zone", () => {
    // 23:30 del 1 en Canarias (UTC+0 en invierno) y 00:30 del 2 en Madrid.
    const event = bankEvent({ occurredAt: "2026-12-01T23:30:00Z", amount: 10 });
    expect(estimateAccountBalance({ checkins, events: [event], timeZone: TZ })?.amount).toBe(210);
    expect(
      estimateAccountBalance({ checkins, events: [event], timeZone: "Europe/Madrid" })?.amount,
    ).toBe(200);
  });

  it("counts what happened after a balance recorded that same day", () => {
    // Anotado el 1 a las 09:00 (Canarias): la compra de las 08:00 ya estaba en
    // el saldo y la de las 14:00 no.
    const today = [{ date: "2026-12-01", amount: 210, recordedAt: "2026-12-01T09:00:00Z" }];
    const events = [
      bankEvent({ id: "before", occurredAt: "2026-12-01T08:00:00Z", amount: 99 }),
      bankEvent({ id: "after", occurredAt: "2026-12-01T14:00:00Z", amount: 12 }),
    ];
    const estimate = estimateAccountBalance({ checkins: today, events, timeZone: TZ });
    expect(estimate).toMatchObject({ amount: 198, estimated: true, asOf: "2026-12-01" });
    expect(estimate?.movements.map((event) => event.id)).toEqual(["after"]);
    expect(bankEventsSince(events, today[0], TZ).map((event) => event.id)).toEqual(["after"]);
  });

  it("takes a balance recorded on a later day as the whole day's", () => {
    const backdated = [{ date: "2026-12-01", amount: 210, recordedAt: "2026-12-03T09:00:00Z" }];
    const events = [bankEvent({ occurredAt: "2026-12-01T14:00:00Z", amount: 12 })];
    expect(estimateAccountBalance({ checkins: backdated, events, timeZone: TZ })).toMatchObject({
      amount: 210,
      estimated: false,
    });
    expect(bankEventsSince(events, backdated[0], TZ)).toEqual([]);
  });

  it("replaces the estimate with the balance the bank reports", () => {
    const estimate = estimateAccountBalance({
      checkins,
      timeZone: TZ,
      events: [
        bankEvent({ id: "a", occurredAt: "2026-12-02T10:00:00Z", amount: 10 }),
        bankEvent({ id: "b", occurredAt: "2026-12-03T10:00:00Z", amount: 20, reportedBalance: 150 }),
        bankEvent({ id: "c", occurredAt: "2026-12-04T10:00:00Z", amount: 5 }),
      ],
    });
    expect(estimate).toMatchObject({
      amount: 145,
      base: { kind: "reported", amount: 150, date: "2026-12-03", eventId: "b" },
      estimated: true,
    });
    expect(estimate?.movements.map((event) => event.id)).toEqual(["c"]);
  });

  it("starts from a reported balance without any checkin", () => {
    expect(
      estimateAccountBalance({
        checkins: [],
        timeZone: TZ,
        events: [
          bankEvent({ id: "before", occurredAt: "2026-12-02T10:00:00Z", amount: 10 }),
          bankEvent({ id: "b", occurredAt: "2026-12-03T10:00:00Z", reportedBalance: -20 }),
          bankEvent({ id: "c", kind: "income", direction: "in", occurredAt: "2026-12-04T10:00:00Z", amount: 50 }),
        ],
      }),
    ).toMatchObject({ amount: 30, base: { kind: "reported" } });
  });

  it("has no estimate without a checkin or a reported balance", () => {
    expect(estimateAccountBalance({ checkins: [], events: [bankEvent()], timeZone: TZ })).toBeNull();
  });

  it("is the checkin itself when nothing happened after it", () => {
    expect(
      estimateAccountBalance({
        checkins,
        timeZone: TZ,
        events: [bankEvent({ occurredAt: "2026-11-25T10:00:00Z" })],
      }),
    ).toMatchObject({ amount: 210, estimated: false, movements: [], asOf: "2026-12-01" });
  });

  it("ignores an older reported balance than the checkin", () => {
    expect(
      estimateAccountBalance({
        checkins,
        timeZone: TZ,
        events: [bankEvent({ occurredAt: "2026-11-30T10:00:00Z", reportedBalance: 999 })],
      }),
    ).toMatchObject({ amount: 210, estimated: false });
  });
});

describe("bankEventsSince", () => {
  it("lists every movement after the checkin day, newest first", () => {
    const events = [
      bankEvent({ id: "old", occurredAt: "2026-11-30T10:00:00Z" }),
      bankEvent({ id: "a", occurredAt: "2026-12-02T10:00:00Z" }),
      bankEvent({ id: "b", occurredAt: "2026-12-03T10:00:00Z", status: "ignored" }),
    ];
    expect(bankEventsSince(events, { date: "2026-12-01" }, TZ).map((event) => event.id)).toEqual([
      "b",
      "a",
    ]);
    expect(bankEventsSince(events, null, TZ)).toHaveLength(3);
  });

  it("reads the local day of a movement", () => {
    expect(bankEventLocalDate({ occurredAt: "2026-12-01T23:30:00Z" }, "Europe/Madrid")).toBe(
      "2026-12-02",
    );
  });
});
