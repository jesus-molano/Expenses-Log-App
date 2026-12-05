import { describe, expect, it } from "vitest";
import { matchableOccurrences, matchBankEventToOccurrence, namesMatch } from "./bank-matching";
import { emptyStore } from "./seed";
import type { ExpenseOccurrenceOverride, ExpenseStore, ExpenseTemplate } from "./types";

const at = "2026-10-01T10:00:00.000Z";

function template(
  id: string,
  name: string,
  amount: number,
  dueDay: number,
  startDate = "2026-09-01",
): ExpenseTemplate {
  return {
    id,
    userId: "demo",
    name,
    description: "",
    amount,
    currency: "EUR",
    categoryId: "cat",
    startDate,
    dueDay,
    recurrence: { frequency: "monthly" },
    active: true,
    createdAt: at,
    updatedAt: at,
  };
}

function paid(templateId: string, occurrenceDate: string): ExpenseOccurrenceOverride {
  return {
    id: `ovr:${templateId}:${occurrenceDate}`,
    userId: "demo",
    templateId,
    occurrenceDate,
    status: "paid",
    paidAt: `${occurrenceDate}T09:00:00.000Z`,
    amountPaid: 1,
    updatedAt: `${occurrenceDate}T09:00:00.000Z`,
  };
}

// Jueves 10 de diciembre de 2026. Luz (Endesa) 60 € el 9, Internet 45 € el
// 11, Gimnasio 45 € el 12 y el seguro de noviembre (30 €) sin pagar.
const store: ExpenseStore = {
  ...emptyStore,
  templates: [
    template("power", "Luz Endesa", 60, 9),
    template("internet", "Internet", 45, 11),
    template("gym", "Gimnasio", 45, 12),
    template("insurance", "Seguro", 30, 28),
    template("rent", "Alquiler", 700, 1),
  ],
  overrides: [
    paid("power", "2026-09-09"),
    paid("power", "2026-10-09"),
    paid("power", "2026-11-09"),
    paid("internet", "2026-09-11"),
    paid("internet", "2026-10-11"),
    paid("internet", "2026-11-11"),
    paid("gym", "2026-09-12"),
    paid("gym", "2026-10-12"),
    paid("gym", "2026-11-12"),
    paid("insurance", "2026-09-28"),
    paid("insurance", "2026-10-28"),
    paid("rent", "2026-09-01"),
    paid("rent", "2026-10-01"),
    paid("rent", "2026-11-01"),
    paid("rent", "2026-12-01"),
  ],
};
const TODAY = "2026-12-10";
const occurrences = matchableOccurrences(store, TODAY);

function out(amount: number, merchant: string | null, occurredOn = TODAY) {
  return { direction: "out" as const, amount, merchant, occurredOn };
}

describe("matchableOccurrences", () => {
  it("lists what is due this month and what was left from the previous one", () => {
    expect(occurrences.map((occurrence) => occurrence.id).sort()).toEqual([
      "gym:2026-12-12",
      "insurance:2026-11-28",
      "insurance:2026-12-28",
      "internet:2026-12-11",
      "power:2026-12-09",
    ]);
  });
});

describe("matchBankEventToOccurrence", () => {
  it("matches by name and a similar amount within five days", () => {
    expect(matchBankEventToOccurrence(out(61.3, "ENDESA ENERGIA"), occurrences)?.id).toBe(
      "power:2026-12-09",
    );
    expect(matchBankEventToOccurrence(out(57.5, "LUZ ENDESA SAU"), occurrences)?.id).toBe(
      "power:2026-12-09",
    );
  });

  it("matches the only occurrence with that exact amount without a name", () => {
    expect(matchBankEventToOccurrence(out(30, null, "2026-12-01"), occurrences)?.id).toBe(
      "insurance:2026-11-28",
    );
  });

  it("does not guess between two occurrences with the same amount", () => {
    expect(matchBankEventToOccurrence(out(45, "CARGO SEPA"), occurrences)).toBeNull();
    expect(matchBankEventToOccurrence(out(45, "Digi Internet"), occurrences)?.id).toBe(
      "internet:2026-12-11",
    );
  });

  it("does not take a merchant that only starts like a short bill name", () => {
    const withGas = matchableOccurrences(
      { ...store, templates: [...store.templates, template("gas", "Gas", 48, 10)] },
      TODAY,
    );
    expect(matchBankEventToOccurrence(out(49, "GASOLINERA REPSOL"), withGas)).toBeNull();
    expect(matchBankEventToOccurrence(out(49, "GAS NATURAL FENOSA"), withGas)?.id).toBe(
      "gas:2026-12-10",
    );
  });

  it("rejects amounts outside ±1 € and ±5 %", () => {
    expect(matchBankEventToOccurrence(out(64, "ENDESA"), occurrences)).toBeNull();
    expect(matchBankEventToOccurrence(out(28.4, "SEGURO", "2026-12-01"), occurrences)).toBeNull();
    expect(matchBankEventToOccurrence(out(28.6, "SEGURO", "2026-12-01"), occurrences)?.id).toBe(
      "insurance:2026-11-28",
    );
  });

  it("rejects dates more than five days from the expected charge", () => {
    expect(matchBankEventToOccurrence(out(60, "ENDESA", "2026-12-15"), occurrences)).toBeNull();
    expect(matchBankEventToOccurrence(out(60, "ENDESA", "2026-12-14"), occurrences)?.id).toBe(
      "power:2026-12-09",
    );
  });

  it("only matches money going out and occurrences still due", () => {
    expect(
      matchBankEventToOccurrence({ ...out(60, "ENDESA"), direction: "in" }, occurrences),
    ).toBeNull();
    expect(
      matchBankEventToOccurrence(
        out(60, "ENDESA"),
        occurrences.map((occurrence) => ({ ...occurrence, status: "paid" as const })),
      ),
    ).toBeNull();
  });
});

describe("namesMatch", () => {
  it.each([
    ["NETFLIX.COM", "Netflix", true],
    ["Netflix", "Netflix España", true],
    ["ENDESA ENERGIA", "Luz (Endesa)", true],
    ["PAYPAL *NETFLIX", "Netflix", true],
    ["VODAFONEONO", "Vodafone", true],
    ["AGUAS DE VALENCIA", "Agua", true],
    ["MERCADONA", "Netflix", false],
    // Un trozo de palabra corto no es el mismo nombre.
    ["GASOLINERA REPSOL", "Gas", false],
    ["BAR", "Barbería", false],
    ["CARIBIAN BAR", "IBI", false],
    ["LUZON MODA", "Luz", false],
    ["AB", "AB", false],
    [null, "Netflix", false],
  ] as const)("%s vs %s → %s", (merchant, name, expected) => {
    expect(namesMatch(merchant, name)).toBe(expected);
  });
});
