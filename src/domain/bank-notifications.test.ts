import { describe, expect, it } from "vitest";
import { formatCurrency } from "./calendar";
import {
  bankNotificationDedupeKey,
  buildBankEventSummary,
  detectBank,
  isIgnoredBankNotification,
  parseBankNotification,
  resolvePostedAt,
  type BankNotificationInput,
  type ParsedBankEvent,
} from "./bank-notifications";

const NOW = new Date("2026-12-05T10:30:20.000Z");
const BBVA = { app: "BBVA", package: "com.bbva.bbvacontigo" };
const SABADELL = { app: "Sabadell", package: "net.inverline.bancosabadell.officelocator.android" };

function parse(input: BankNotificationInput) {
  return parseBankNotification(input, NOW);
}

function parsed(input: BankNotificationInput): ParsedBankEvent {
  const result = parse(input);
  if (isIgnoredBankNotification(result)) {
    throw new Error(`Expected a parsed event, got ${result.ignored}`);
  }
  return result;
}

describe("detectBank", () => {
  it.each([
    [{ app: "BBVA" }, "bbva"],
    [{ package: "com.bbva.bbvacontigo" }, "bbva"],
    [{ app: "Banco Sabadell" }, "sabadell"],
    [{ app: "SABADELL" }, "sabadell"],
    [{ package: "net.inverline.bancosabadell.officelocator.android" }, "sabadell"],
    [{ app: "ING" }, "other"],
    [{}, "other"],
  ] as const)("reads %o as %s", (input, bank) => {
    expect(detectBank(input)).toBe(bank);
  });
});

describe("parseBankNotification: BBVA", () => {
  it("reads a card purchase with merchant and card digits", () => {
    expect(
      parsed({
        ...BBVA,
        title: "Compra con tarjeta",
        text: "Has pagado 18,00 € en MERCADONA con tu tarjeta ·· 1234",
      }),
    ).toMatchObject({
      bank: "bbva",
      kind: "purchase",
      direction: "out",
      amount: 18,
      merchant: "MERCADONA",
      cardLast4: "1234",
      reportedBalance: null,
      status: "new",
      summary: `Compra ${formatCurrency(18)} · MERCADONA`,
    });
  });

  it("reads the bank-specific purchase phrase", () => {
    expect(
      parsed({
        ...BBVA,
        text: "Has realizado una compra de 42,15€ en AMAZON.ES con la tarjeta terminada en 9876",
      }),
    ).toMatchObject({ kind: "purchase", amount: 42.15, merchant: "AMAZON.ES", cardLast4: "9876" });
  });

  it("reads a sent and a received Bizum", () => {
    expect(
      parsed({ ...BBVA, title: "Bizum enviado", text: "Has enviado 20,00 € a Juan García" }),
    ).toMatchObject({ kind: "bizum_out", direction: "out", amount: 20, merchant: "Juan García" });
    expect(
      parsed({ ...BBVA, text: "Te han enviado un Bizum de 15 € de Marta. Concepto: cena" }),
    ).toMatchObject({ kind: "bizum_in", direction: "in", amount: 15, merchant: "Marta" });
  });

  it("reads a payroll income", () => {
    expect(
      parsed({ ...BBVA, title: "Ingreso recibido", text: "Nómina de EMPRESA SL: 1.850,40 € en tu cuenta" }),
    ).toMatchObject({ kind: "income", direction: "in", amount: 1850.4, merchant: "EMPRESA SL" });
  });

  it("reads a refund as income although it mentions a purchase", () => {
    expect(
      parsed({ ...BBVA, text: "Devolución de una compra: 25,99 € en ZALANDO" }),
    ).toMatchObject({ kind: "income", direction: "in", amount: 25.99, merchant: "ZALANDO" });
  });

  it("reads a sent transfer", () => {
    expect(
      parsed({ ...BBVA, text: "Has enviado una transferencia de 300,00 € a Alquileres Pérez" }),
    ).toMatchObject({ kind: "transfer_out", direction: "out", amount: 300, merchant: "Alquileres Pérez" });
  });
});

describe("parseBankNotification: Sabadell", () => {
  it("reads a direct debit with the company before the amount", () => {
    expect(
      parsed({ ...SABADELL, title: "Recibo", text: "Recibo de ENDESA ENERGIA por 45,30 EUR" }),
    ).toMatchObject({
      bank: "sabadell",
      kind: "direct_debit",
      direction: "out",
      amount: 45.3,
      merchant: "ENDESA ENERGIA",
      summary: `Recibo ${formatCurrency(45.3)} · ENDESA ENERGIA`,
    });
  });

  it("reads a direct debit with the company after the amount", () => {
    expect(
      parsed({ ...SABADELL, text: "Cargo de recibo de 60,00 € de VODAFONE ESPAÑA. Saldo: 1.140,00 €" }),
    ).toMatchObject({ kind: "direct_debit", amount: 60, merchant: "VODAFONE ESPAÑA", reportedBalance: 1140 });
  });

  it("reads a domiciliación and an adeudo", () => {
    expect(parsed({ ...SABADELL, text: "Domiciliación: 9,99 € de NETFLIX" })).toMatchObject({
      kind: "direct_debit",
      amount: 9.99,
      merchant: "NETFLIX",
    });
    expect(parsed({ ...SABADELL, text: "Adeudo de recibo 30 € MAPFRE" })).toMatchObject({
      kind: "direct_debit",
      amount: 30,
    });
  });

  it("reads the bank-specific card phrase and the balance after it", () => {
    expect(
      parsed({
        ...SABADELL,
        text: "Operación con tarjeta *4321 en CAFETERIA LUNA por 3,50 EUR. Saldo disponible: 206,50 EUR",
      }),
    ).toMatchObject({
      kind: "purchase",
      amount: 3.5,
      cardLast4: "4321",
      reportedBalance: 206.5,
    });
  });

  it("reads a cash withdrawal as a card purchase", () => {
    expect(parsed({ ...SABADELL, text: "Retirada de efectivo de 50,00 € en cajero SABADELL" })).toMatchObject({
      kind: "purchase",
      direction: "out",
      amount: 50,
      merchant: "cajero SABADELL",
    });
  });

  it("reads an abono and a received transfer", () => {
    expect(parsed({ ...SABADELL, text: "Abono de 120,00 € de SEGURIDAD SOCIAL" })).toMatchObject({
      kind: "income",
      direction: "in",
      merchant: "SEGURIDAD SOCIAL",
    });
    expect(parsed({ ...SABADELL, text: "Transferencia recibida de 75 € de Lucía" })).toMatchObject({
      kind: "income",
      direction: "in",
      amount: 75,
    });
  });
});

describe("parseBankNotification: amounts", () => {
  it.each([
    ["Compra de 12,00 € en BAR", 12],
    ["Compra de 12,00€ en BAR", 12],
    ["Compra de 1.234,56 € en BAR", 1234.56],
    ["Compra de 12 € en BAR", 12],
    ["Compra de 12.00 EUR en BAR", 12],
    ["Compra de 12,5 euros en BAR", 12.5],
    ["Compra de 12.345 € en BAR", 12345],
    ["Compra de EUR 7,10 en BAR", 7.1],
  ])("reads %s", (text, amount) => {
    expect(parsed({ app: "Otro", text }).amount).toBe(amount);
  });

  it("keeps negative signs out of the amount and uses them for the direction", () => {
    expect(parsed({ app: "Otro", text: "Movimiento en tu cuenta: -12,00 EUR" })).toMatchObject({
      kind: "unknown",
      direction: "out",
      amount: 12,
      status: "needs_review",
    });
    expect(parsed({ app: "Otro", text: "Movimiento en tu cuenta: +40,00 EUR" })).toMatchObject({
      direction: "in",
      amount: 40,
    });
    expect(parsed({ ...BBVA, text: "Cargo de -9,99 EUR en SPOTIFY" })).toMatchObject({
      kind: "purchase",
      direction: "out",
      amount: 9.99,
    });
  });

  it("uses the first amount that is not a balance", () => {
    expect(
      parsed({ ...BBVA, text: "Saldo disponible: 198,00 €. Has pagado 12,00 € en MERCADONA" }),
    ).toMatchObject({ amount: 12, reportedBalance: 198, merchant: "MERCADONA" });
  });

  it("reads the balance phrases", () => {
    expect(parsed({ ...BBVA, text: "Compra de 12 € en BAR. Saldo actual de 1.000,10 €" }).reportedBalance).toBe(1000.1);
    expect(parsed({ ...BBVA, text: "Compra de 12 € en BAR. Tu saldo es de 50 €" }).reportedBalance).toBe(50);
    expect(parsed({ ...BBVA, text: "Compra de 12 € en BAR. Saldo: -35,00 €" }).reportedBalance).toBe(-35);
    // "Saldo tras la compra de 12 €": el 12 sigue siendo el movimiento.
    expect(parsed({ ...BBVA, text: "Saldo tras la compra de 12 € en BAR" })).toMatchObject({
      amount: 12,
      reportedBalance: null,
    });
  });

  it("collapses double spaces and line breaks", () => {
    expect(
      parsed({
        ...BBVA,
        title: "  Compra  con tarjeta ",
        text: "Has pagado   18,00 €\n\n en   SUPERMERCADOS   DIA\ncon tu tarjeta *1234",
      }),
    ).toMatchObject({ amount: 18, merchant: "SUPERMERCADOS DIA", cardLast4: "1234" });
  });

  it("stops the merchant at punctuation, card phrases, dates and times", () => {
    expect(parsed({ ...BBVA, text: "Compra de 5 € en ZARA, Madrid" }).merchant).toBe("ZARA");
    expect(parsed({ ...BBVA, text: "Compra de 5 € en ZARA el 03/12" }).merchant).toBe("ZARA");
    expect(parsed({ ...BBVA, text: "Compra de 5 € a las 14:30 en ZARA" }).merchant).toBe("ZARA");
    expect(parsed({ ...BBVA, text: "Compra de 5 € en ZARA con tu tarjeta" }).merchant).toBe("ZARA");
    expect(parsed({ ...BBVA, text: "Pago de 9,99 € a NETFLIX.COM" }).merchant).toBe("NETFLIX.COM");
    expect(parsed({ ...BBVA, text: "Ingreso de 100 € en tu cuenta" }).merchant).toBeNull();
    expect(
      parsed({ ...BBVA, text: `Compra de 5 € en ${"MUY LARGO ".repeat(10)}` }).merchant?.length,
    ).toBeLessThanOrEqual(60);
  });
});

describe("parseBankNotification: ignored", () => {
  it.each([
    "Tu código de verificación es 123456",
    "Código para tu compra de 12,00 € en AMAZON: 482913. No lo compartas.",
    "Clave de firma: 5521",
    "OTP 991234 para la operación de 300 €",
    "No compartas tu contraseña con nadie",
    "Autoriza la compra de 49,99 € en la app",
    "Compra de 12,00 € en AMAZON. Cód. seguridad: 4821",
  ])("never stores the security message %s", (text) => {
    expect(parse({ ...BBVA, text })).toEqual({ ignored: "security" });
  });

  it("ignores promotions", () => {
    expect(
      parse({ ...BBVA, text: "Consigue un 5% de descuento en tu próxima compra de más de 50 €" }),
    ).toEqual({ ignored: "promotion" });
    expect(
      parse({ ...SABADELL, text: "Oferta: préstamo de 6.000 € sin intereses. Pídelo ya" }),
    ).toEqual({ ignored: "promotion" });
  });

  it("keeps a purchase followed by an upsell", () => {
    expect(
      parsed({ ...BBVA, text: "Has pagado 300,00 € en MEDIAMARKT. Fracciónala sin intereses." }),
    ).toMatchObject({ kind: "purchase", amount: 300, merchant: "MEDIAMARKT" });
    // "¡" empieza otra frase aunque vaya detrás de una coma.
    expect(
      parsed({ ...BBVA, text: "Has pagado 30,00 € en ZARA, ¡fracciónala sin intereses!" }),
    ).toMatchObject({ kind: "purchase", amount: 30, merchant: "ZARA" });
    expect(
      parse({ ...BBVA, text: "¡Consigue 10 € de descuento en tu próxima compra!" }),
    ).toEqual({ ignored: "promotion" });
  });

  it("needs both an amount and a transaction keyword", () => {
    expect(parse({ ...BBVA, text: "Tienes una nueva notificación" })).toEqual({ ignored: "no_amount" });
    expect(parse({ ...BBVA, text: "Te quedan 120 € de límite" })).toEqual({ ignored: "no_keyword" });
    expect(parse({ ...BBVA, text: "Has pagado en MERCADONA" })).toEqual({ ignored: "no_amount" });
    expect(parse({ ...BBVA, text: "Saldo disponible: 300 €" })).toEqual({ ignored: "no_amount" });
    expect(parse({ ...BBVA, title: "", text: "   " })).toEqual({ ignored: "empty" });
  });
});

describe("parseBankNotification: review and dedupe", () => {
  it("leaves a Bizum without direction for review", () => {
    expect(parsed({ ...BBVA, text: "Bizum de 20,00 € con Juan" })).toMatchObject({
      kind: "unknown",
      status: "needs_review",
    });
  });

  it("gives the same key to the same notification fired twice within a minute", () => {
    const input = { ...BBVA, title: "Compra", text: "Has pagado 18,00 € en MERCADONA" };
    const first = parseBankNotification(input, new Date("2026-12-05T10:30:05Z"));
    const second = parseBankNotification(
      { ...input, text: "Has pagado  18,00 €  en mercadona" },
      new Date("2026-12-05T10:30:50Z"),
    );
    const later = parseBankNotification(input, new Date("2026-12-05T10:32:00Z"));
    const otherBank = parseBankNotification({ ...input, ...SABADELL }, new Date("2026-12-05T10:30:05Z"));
    expect(isIgnoredBankNotification(first)).toBe(false);
    if (
      isIgnoredBankNotification(first) ||
      isIgnoredBankNotification(second) ||
      isIgnoredBankNotification(later) ||
      isIgnoredBankNotification(otherBank)
    ) {
      return;
    }
    expect(second.dedupeKey).toBe(first.dedupeKey);
    expect(later.dedupeKey).not.toBe(first.dedupeKey);
    expect(otherBank.dedupeKey).not.toBe(first.dedupeKey);
  });

  it("rounds postedAt to the minute for the key", () => {
    expect(
      bankNotificationDedupeKey("bbva", "Compra 5 €", "2026-12-05T10:30:01Z", NOW),
    ).toBe(bankNotificationDedupeKey("bbva", "Compra 5 €", "2026-12-05T10:30:59Z", NOW));
  });

  it("reads postedAt as ISO or epoch and falls back to now", () => {
    expect(resolvePostedAt("2026-12-05T09:00:00Z", NOW).toISOString()).toBe("2026-12-05T09:00:00.000Z");
    expect(resolvePostedAt("1796461200", NOW).toISOString()).toBe("2026-12-05T09:00:00.000Z");
    expect(resolvePostedAt(1796461200000, NOW).toISOString()).toBe("2026-12-05T09:00:00.000Z");
    expect(resolvePostedAt("05/12/2026 09:00", NOW)).toBe(NOW);
    expect(resolvePostedAt("2027-01-01T00:00:00Z", NOW)).toBe(NOW);
    expect(resolvePostedAt(undefined, NOW)).toBe(NOW);
  });

  it("keeps account numbers and phone numbers out of the merchant", () => {
    expect(
      parsed({
        ...BBVA,
        text: "Has recibido una transferencia de 1.500,00 € de EMPRESA SA en tu cuenta ES12 3456 7890 1234",
      }),
    ).toMatchObject({ kind: "income", merchant: "EMPRESA SA" });
    const transfer = parsed({
      ...BBVA,
      text: "Transferencia recibida de 300 € de JUAN PEREZ ES7600811234561234567890",
    });
    expect(transfer.merchant).toBe("JUAN PEREZ");
    expect(transfer.summary).not.toMatch(/\d{6}/);
    expect(
      parsed({ ...SABADELL, text: "Has enviado un Bizum de 10 € a +34 600 123 456" }).merchant,
    ).toBeNull();
  });

  it("also takes the previous minute's key as a duplicate when there is no postedAt", () => {
    const input = { ...BBVA, text: "Has pagado 18,00 € en MERCADONA" };
    const late = parsed(input);
    const early = parseBankNotification(input, new Date(NOW.getTime() - 30_000));
    if (isIgnoredBankNotification(early)) throw new Error("Expected a parsed event");
    // 10:29:50 y 10:30:20: un disparo a cada lado del cambio de minuto.
    expect(late.dedupeKey).not.toBe(early.dedupeKey);
    expect(late.nearbyDedupeKeys).toEqual([early.dedupeKey]);
    expect(parsed({ ...input, postedAt: "2026-12-05T10:30:00Z" }).nearbyDedupeKeys).toEqual([]);
  });

  it("never stores the raw text in the summary", () => {
    const event = parsed({
      ...BBVA,
      text: "Has pagado 18,00 € en MERCADONA con tu tarjeta *1234. Saldo: 900 €",
    });
    expect(event.summary).toBe(`Compra ${formatCurrency(18)} · MERCADONA`);
    expect(event.summary).not.toContain("1234");
  });

  it("builds the summary with other labels", () => {
    expect(
      buildBankEventSummary(
        { kind: "income", amount: 5, merchant: null },
        {
          purchase: "Purchase",
          bizum_out: "Bizum sent",
          bizum_in: "Bizum received",
          direct_debit: "Direct debit",
          transfer_out: "Transfer sent",
          income: "Income",
          unknown: "Transaction",
        },
      ),
    ).toBe(`Income ${formatCurrency(5)}`);
  });
});
