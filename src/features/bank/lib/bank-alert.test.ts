import { describe, expect, it } from "vitest";
import type { BankEvent } from "@/domain/bank-events";
import { emptyStore } from "@/domain/seed";
import type { ExpenseStore, ExpenseTemplate } from "@/domain/types";
import { buildBankAlertPayload, evaluateBankAlert } from "./bank-alert";

const at = "2026-11-01T10:00:00.000Z";
const NOW = new Date("2026-12-10T12:00:00.000Z");

function template(id: string, name: string, amount: number, dueDay: number): ExpenseTemplate {
  return {
    id,
    userId: "demo",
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

function event(overrides: Partial<BankEvent>): BankEvent {
  return {
    id: "buy",
    bank: "sabadell",
    kind: "purchase",
    direction: "out",
    amount: 12,
    merchant: "MERCADONA",
    cardLast4: null,
    reportedBalance: null,
    occurredAt: "2026-12-10T11:00:00.000Z",
    status: "new",
    summary: null,
    accountId: "sabadell",
    createdAt: "2026-12-10T11:00:01.000Z",
    ...overrides,
  };
}

// Sabadell (recibos) 210 € ayer; quedan la luz (60 €) y el alquiler (140 €).
const store: ExpenseStore = {
  ...emptyStore,
  preferences: { theme: "vice-afterglow", language: "en" },
  templates: [template("power", "Luz", 60, 12), template("rent", "Alquiler", 140, 20)],
  finance: {
    ...emptyStore.finance,
    balanceAccounts: {
      sabadell: { name: "Sabadell", role: "bills", order: 0, bankSource: "sabadell", createdAt: at, updatedAt: at },
      bbva: { name: "BBVA", role: "spending", order: 1, bankSource: "bbva", createdAt: at, updatedAt: at },
    },
    accountCheckins: {
      "sabadell:2026-12-09": { amount: 210, updatedAt: at },
      "bbva:2026-12-09": { amount: 50, updatedAt: at },
    },
  },
};

describe("evaluateBankAlert", () => {
  it("compares the estimated bills balance with what is still pending", () => {
    const buy = event({});
    const alert = evaluateBankAlert({ store, event: buy, events: [buy], threshold: 0, now: NOW });
    expect(alert).toEqual({
      language: "en",
      accountLabel: "Sabadell",
      balance: 198,
      pending: 200,
      leftover: -2,
    });
    const payload = buildBankAlertPayload(alert!, buy);
    expect(payload.title).toMatch(/^Purchase 12,00\s€ · MERCADONA$/);
    expect(payload.body).toMatch(/^Sabadell: about 198,00\s€ left and 200,00\s€ of bills still due \(2,00\s€ short\)$/);
    expect(payload).toMatchObject({ url: "/accounts", tag: "bank_alert:buy", lang: "en" });
  });

  it("does not count as pending a bill an unapplied charge already paid", () => {
    const power = event({ id: "power", kind: "direct_debit", amount: 60, merchant: "LUZ", occurredAt: "2026-12-10T08:00:00.000Z" });
    const buy = event({});
    // 210 − 60 − 12 = 138 frente a 140 pendientes (la luz ya salió).
    expect(
      evaluateBankAlert({ store, event: buy, events: [power, buy], threshold: 0, now: NOW }),
    ).toMatchObject({ balance: 138, pending: 140, leftover: -2 });
    expect(
      evaluateBankAlert({ store, event: buy, events: [power, buy], threshold: -5, now: NOW }),
    ).toBeNull();
    // Igual si la app ya lo aplicó pero el store del servidor aún no tiene el
    // pago.
    const applied = { ...power, status: "applied" as const };
    expect(
      evaluateBankAlert({ store, event: buy, events: [applied, buy], threshold: 0, now: NOW }),
    ).toMatchObject({ balance: 138, pending: 140 });
    // Uno ignorado no cuenta para el saldo ni paga nada.
    const ignored = { ...power, status: "ignored" as const };
    expect(
      evaluateBankAlert({ store, event: buy, events: [ignored, buy], threshold: 0, now: NOW }),
    ).toMatchObject({ balance: 198, pending: 200 });
  });

  it("only warns for charges of a bills account", () => {
    const fromSpending = event({ bank: "bbva", accountId: "bbva", amount: 200 });
    expect(
      evaluateBankAlert({ store, event: fromSpending, events: [fromSpending], threshold: 0, now: NOW }),
    ).toBeNull();
    const income = event({ direction: "in", kind: "income" });
    expect(evaluateBankAlert({ store, event: income, events: [income], threshold: 0, now: NOW })).toBeNull();
  });

  it("needs a balance to compare with", () => {
    const noBalance: ExpenseStore = {
      ...store,
      finance: { ...store.finance, accountCheckins: {} },
    };
    const buy = event({});
    expect(evaluateBankAlert({ store: noBalance, event: buy, events: [buy], threshold: 0, now: NOW })).toBeNull();
  });
});
