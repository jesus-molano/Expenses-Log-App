import { parseISO } from "date-fns";
import { periodRange } from "./budget-cycle";
import { activeBudgetMonth, selectCarryOverOccurrences } from "./budget-month";
import type { BankEvent } from "./bank-events";
import { daysBetween } from "./calendar";
import { occurrencesDueBetween } from "./finance";
import { foldText, hasWord, wordsOf } from "./text";
import type { AppLanguage, ExpenseOccurrence, ExpenseStore } from "./types";

// Un cargo del banco es un recibo pendiente si el importe se parece (±1 € o
// ±5 %), la fecha está a 5 días o menos del cargo previsto y, además, el
// comercio se parece al nombre del gasto o es el único recibo con ese importe
// exacto en esas fechas.
export const MATCH_AMOUNT_TOLERANCE = 1;
export const MATCH_AMOUNT_RATIO = 0.05;
export const MATCH_DAYS = 5;
// Palabras del nombre de un gasto que cuentan para compararlo con el comercio.
const MIN_NAME_WORD_LENGTH = 4;

export type MatchableBankEvent = Pick<BankEvent, "direction" | "amount" | "merchant"> & {
  // Día del movimiento en la zona del usuario.
  occurredOn: string;
};

// Recibos que un cargo del banco puede pagar: lo pendiente del mes activo y lo
// que quedó pendiente del anterior. Lo usan la app (para marcarlo pagado) y el
// servidor (para no avisar de un recibo que ya se esperaba).
export function matchableOccurrences(
  store: ExpenseStore,
  today: string,
  language: AppLanguage = "es",
): ExpenseOccurrence[] {
  const { monthId, cycle } = activeBudgetMonth(store.finance, today);
  const range = periodRange(monthId, cycle);
  const current = occurrencesDueBetween(store, range.start, range.end, language);
  const carryOver = selectCarryOverOccurrences(store, parseISO(today), language, monthId, cycle);
  const seen = new Set<string>();
  return [...carryOver, ...current].filter((occurrence) => {
    if (occurrence.status !== "due" || seen.has(occurrence.id)) return false;
    seen.add(occurrence.id);
    return true;
  });
}

export function matchBankEventToOccurrence(
  event: MatchableBankEvent,
  occurrences: ExpenseOccurrence[],
): ExpenseOccurrence | null {
  if (event.direction !== "out") return null;
  const inWindow = occurrences.filter(
    (occurrence) =>
      occurrence.status === "due" &&
      Math.abs(daysBetween(event.occurredOn, occurrence.estimatedChargeDate)) <= MATCH_DAYS,
  );
  const exactAmount = inWindow.filter(
    (occurrence) => cents(occurrence.template.amount) === cents(event.amount),
  );

  const confident = inWindow.flatMap((occurrence) => {
    const amountGap = Math.abs(occurrence.template.amount - event.amount);
    if (amountGap > Math.max(MATCH_AMOUNT_TOLERANCE, occurrence.template.amount * MATCH_AMOUNT_RATIO)) {
      return [];
    }
    const named = namesMatch(event.merchant, occurrence.template.name);
    const onlyWithAmount = exactAmount.length === 1 && exactAmount[0] === occurrence;
    if (!named && !onlyWithAmount) return [];
    return [
      {
        occurrence,
        named,
        amountGap,
        dayGap: Math.abs(daysBetween(event.occurredOn, occurrence.estimatedChargeDate)),
      },
    ];
  });

  // Con varios posibles, el que tiene el nombre, el importe más cercano y la
  // fecha más cercana.
  confident.sort(
    (a, b) =>
      Number(b.named) - Number(a.named) || a.amountGap - b.amountGap || a.dayGap - b.dayGap,
  );
  return confident[0]?.occurrence ?? null;
}

// El comercio contiene el nombre del gasto o al revés, en palabras completas
// ("NETFLIX.COM" y "Netflix"), o empieza una palabra con él si tiene
// sustancia ("VODAFONEONO" y "Vodafone"), o comparten una palabra con
// sustancia ("ENDESA ENERGIA" y "Luz Endesa"). Un trozo de palabra no basta:
// "Gas" no es "GASOLINERA" ni "Bar" es "BARBERIA".
export function namesMatch(merchant: string | null, name: string) {
  if (!merchant) return false;
  const left = wordsOf(foldText(merchant)).join(" ");
  const right = wordsOf(foldText(name)).join(" ");
  if (left.length < 3 || right.length < 3) return false;
  const [shorter, longer] = left.length <= right.length ? [left, right] : [right, left];
  if (hasWord(longer, shorter)) return true;
  if (shorter.length >= MIN_NAME_WORD_LENGTH && startsWord(longer, shorter)) return true;
  const merchantWords = new Set(wordsOf(left));
  return wordsOf(right).some(
    (word) => word.length >= MIN_NAME_WORD_LENGTH && merchantWords.has(word),
  );
}

// `prefix` empieza una palabra de `text` (los dos ya plegados).
function startsWord(text: string, prefix: string) {
  const escaped = prefix.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
  return new RegExp(`(^|[^\\p{L}\\p{N}])${escaped}`, "u").test(text);
}

function cents(value: number) {
  return Math.round(value * 100);
}
