import { describe, expect, it } from "vitest";
import type { BankEvent } from "@/domain/bank-events";
import { emptyStore } from "@/domain/seed";
import type { ExpenseStore, ExpenseTemplate } from "@/domain/types";
import { planBankEventApplication } from "./apply-bank-events";

const at = "2026-11-01T10:00:00.000Z";
// Jueves 10 de diciembre, 12:00 en Canarias.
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
    id: "event",
    bank: "sabadell",
    kind: "direct_debit",
    direction: "out",
    amount: 60,
    merchant: "ENDESA",
    cardLast4: null,
    reportedBalance: null,
    occurredAt: "2026-12-10T09:00:00.000Z",
    status: "new",
    summary: null,
    accountId: null,
    createdAt: "2026-12-10T09:00:01.000Z",
    ...overrides,
  };
}

const store: ExpenseStore = {
  ...emptyStore,
  templates: [template("power", "Luz Endesa", 60, 11), template("water", "Agua", 20, 12)],
  finance: {
    ...emptyStore.finance,
    balanceAccounts: {
      sabadell: { name: "Sabadell", role: "bills", order: 0, bankSource: "sabadell", createdAt: at, updatedAt: at },
    },
  },
};

describe("planBankEventApplication", () => {
  it("pays the bill a new charge matches, with its account", () => {
    const [action] = planBankEventApplication([event({ id: "power-charge", amount: 61.3 })], store, NOW);
    expect(action).toMatchObject({
      type: "pay",
      event: { id: "power-charge" },
      occurrence: { id: "power:2026-12-11" },
      accountId: "sabadell",
    });
  });

  it("only counts other new events for the balance, or leaves them for review without an account", () => {
    const actions = planBankEventApplication(
      [
        event({ id: "coffee", kind: "purchase", amount: 2.5, merchant: "BAR" }),
        event({ id: "bbva", bank: "bbva", kind: "purchase", amount: 9, merchant: "ZARA" }),
        event({ id: "income", kind: "income", direction: "in", amount: 60, merchant: "Endesa" }),
      ],
      store,
      NOW,
    );
    expect(actions.map((action) => [action.event.id, action.type])).toEqual([
      ["coffee", "apply"],
      ["bbva", "review"],
      ["income", "apply"],
    ]);
  });

  it("never pays the same bill twice and skips decided events", () => {
    const actions = planBankEventApplication(
      [
        event({ id: "first", occurredAt: "2026-12-10T08:00:00.000Z" }),
        event({ id: "second", occurredAt: "2026-12-10T09:00:00.000Z" }),
        event({ id: "done", status: "applied" }),
        event({ id: "review", status: "needs_review" }),
        event({ id: "ignored", status: "ignored" }),
      ],
      store,
      NOW,
    );
    expect(actions.map((action) => [action.event.id, action.type])).toEqual([
      ["first", "pay"],
      ["second", "apply"],
    ]);
  });

  it("does not pay a bill that is already paid (another device applied it)", () => {
    const paid: ExpenseStore = {
      ...store,
      overrides: [
        {
          id: "ovr:power:2026-12-11",
          userId: "demo",
          templateId: "power",
          occurrenceDate: "2026-12-11",
          status: "paid",
          paidAt: "2026-12-10T09:00:00.000Z",
          amountPaid: 61.3,
          updatedAt: "2026-12-10T09:00:00.000Z",
        },
      ],
    };
    expect(planBankEventApplication([event({ amount: 61.3 })], paid, NOW)).toEqual([
      expect.objectContaining({ type: "apply", accountId: "sabadell" }),
    ]);
  });

  it("does nothing without new events", () => {
    expect(planBankEventApplication([], store, NOW)).toEqual([]);
  });
});
