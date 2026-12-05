import { parseMoneyInput } from "@/shared/money";
import { formatCurrency } from "./calendar";
import { foldText, hasWord } from "./text";
import type { BankSource } from "./types";

// Lectura de las notificaciones del banco que reenvía MacroDroid (BBVA,
// Sabadell u otro) al servidor. Pura: sin red ni base de datos.
//
// Las frases son supuestas: aún no hay notificaciones reales de ninguno de los
// dos bancos. Cada regla es una fila de una tabla (por banco o común), así que
// añadir una frase real es cambiar una línea. Todas se comparan ya plegadas
// (sin tildes ni mayúsculas) y como palabras completas.

export const BANK_EVENT_KINDS = [
  "purchase",
  "bizum_out",
  "bizum_in",
  "direct_debit",
  "transfer_out",
  "income",
  "unknown",
] as const;
export type BankEventKind = (typeof BANK_EVENT_KINDS)[number];

export type BankEventDirection = "out" | "in";

export const BANK_EVENT_STATUSES = ["new", "needs_review", "applied", "ignored"] as const;
export type BankEventStatus = (typeof BANK_EVENT_STATUSES)[number];

// Lo que llega de MacroDroid: el texto de la notificación y de qué app es.
export type BankNotificationInput = {
  app?: string | null;
  package?: string | null;
  title?: string | null;
  text: string;
  // ISO 8601 o epoch (segundos o milisegundos). Cualquier otra cosa se
  // sustituye por la hora de llegada.
  postedAt?: string | number | null;
};

export type ParsedBankEvent = {
  bank: BankSource;
  kind: BankEventKind;
  direction: BankEventDirection;
  // Siempre positivo: el signo lo da `direction`.
  amount: number;
  merchant: string | null;
  cardLast4: string | null;
  // Saldo que dice la propia notificación ("Saldo disponible: 198,00 €").
  reportedBalance: number | null;
  occurredAt: string;
  // "needs_review" si no está claro qué es o en qué sentido va.
  status: Extract<BankEventStatus, "new" | "needs_review">;
  dedupeKey: string;
  // Sin una hora de publicación válida la clave usa la de llegada: la misma
  // notificación disparada dos veces puede caer a ambos lados de un cambio de
  // minuto. Estas son las claves del minuto anterior que también cuentan como
  // duplicado (vacío si la clave sale de `postedAt`).
  nearbyDedupeKeys: string[];
  // Descripción corta hecha con los campos leídos; nunca el texto original.
  summary: string;
};

export type BankNotificationIgnoreReason =
  // Sin texto.
  | "empty"
  // Códigos, claves o avisos de seguridad: no se guarda nada.
  | "security"
  // Publicidad: lo único con importe eran frases promocionales.
  | "promotion"
  // Sin importe en euros.
  | "no_amount"
  // Con importe, pero sin ninguna palabra de movimiento.
  | "no_keyword";

export type BankNotificationParse = ParsedBankEvent | { ignored: BankNotificationIgnoreReason };

export type BankKindRule = {
  kind: BankEventKind;
  // null: lo decide el signo del importe y el movimiento queda por revisar.
  direction: BankEventDirection | null;
  // Basta con que aparezca una.
  phrases: readonly string[];
  // Además, deben aparecer todas estas (p. ej. "bizum").
  requires?: readonly string[];
};

// De qué banco es: por el nombre de la app o del paquete de Android.
export const BANK_APP_NAMES: Record<Exclude<BankSource, "other">, readonly string[]> = {
  // com.bbva.bbvacontigo
  bbva: ["bbva"],
  // net.inverline.bancosabadell.officelocator.android
  sabadell: ["sabadell"],
};

// Reglas propias de cada banco: se miran antes que las comunes. Sin muestras
// reales todavía; añadir aquí la frase exacta que use cada banco.
export const BANK_KIND_RULES: Record<BankSource, readonly BankKindRule[]> = {
  bbva: [
    { kind: "purchase", direction: "out", phrases: ["has realizado una compra"] },
    { kind: "bizum_in", direction: "in", phrases: ["te han enviado un bizum"] },
  ],
  sabadell: [
    { kind: "purchase", direction: "out", phrases: ["operacion con tarjeta"] },
    { kind: "direct_debit", direction: "out", phrases: ["adeudo de recibo"] },
  ],
  other: [],
};

// Reglas comunes, de la más concreta a la más general: la primera que encaja
// decide. "Devolución de una compra" es un ingreso aunque diga "compra".
export const COMMON_KIND_RULES: readonly BankKindRule[] = [
  {
    kind: "bizum_out",
    direction: "out",
    requires: ["bizum"],
    phrases: ["bizum enviado", "has enviado", "enviado", "has hecho un bizum"],
  },
  {
    kind: "bizum_in",
    direction: "in",
    requires: ["bizum"],
    phrases: ["bizum recibido", "has recibido", "recibido", "te ha enviado", "te han enviado"],
  },
  // Un Bizum sin sentido claro.
  { kind: "unknown", direction: null, phrases: ["bizum"] },
  {
    kind: "income",
    direction: "in",
    phrases: [
      "devolucion",
      "transferencia recibida",
      "has recibido una transferencia",
      "transferencia a tu favor",
    ],
  },
  {
    kind: "transfer_out",
    direction: "out",
    phrases: [
      "transferencia enviada",
      "transferencia emitida",
      "transferencia realizada",
      "has enviado una transferencia",
      "has realizado una transferencia",
      "has hecho una transferencia",
    ],
  },
  {
    kind: "income",
    direction: "in",
    phrases: ["nomina", "ingreso", "abono", "has recibido", "te han ingresado", "te han abonado"],
  },
  {
    kind: "direct_debit",
    direction: "out",
    phrases: ["cargo de recibo", "recibo", "domiciliacion", "adeudo"],
  },
  {
    kind: "purchase",
    direction: "out",
    phrases: ["has pagado", "has comprado", "compra", "pago", "cargo", "retirada", "reintegro"],
  },
  { kind: "bizum_out", direction: "out", phrases: ["has enviado"] },
  // Un movimiento sin tipo: se guarda para revisarlo.
  { kind: "unknown", direction: null, phrases: ["movimiento", "operacion", "transferencia"] },
];

// Códigos de un solo uso y avisos de seguridad: se descartan enteros, aunque
// lleven un importe ("Código para tu compra de 12 €").
export const SECURITY_PHRASES: readonly string[] = [
  "codigo",
  // "Cód. de seguridad".
  "cod",
  "clave",
  "otp",
  "contrasena",
  "verificacion",
  "no compartas",
  "pin",
  "autoriza",
  "autorizar",
  "confirma la operacion",
  "firma la operacion",
];

// Frases de publicidad. Se quita la frase (no la notificación entera): una
// compra puede llevar "Fracciónala sin intereses" detrás.
export const PROMOTION_PHRASES: readonly string[] = [
  "sin intereses",
  "oferta",
  "promocion",
  "descuento",
  "sorteo",
  "te regalamos",
  "regalo",
  "consigue",
  "participa",
  "descubre",
  "aprovecha",
  "fraccionala",
  "aplazala",
];

// Lo que delante de un importe lo convierte en saldo ("Saldo disponible:").
export const BALANCE_PHRASES: readonly string[] = ["saldo"];
const BALANCE_MODIFIERS = ["disponible", "actual", "contable", "restante", "final", "nuevo", "disp", "real"];
const BALANCE_CONNECTORS = [
  "es",
  "de",
  "del",
  "en",
  "tu",
  "la",
  "el",
  "cuenta",
  "queda",
  "quedan",
  "ahora",
  "tras",
  "operacion",
  "movimiento",
];

// Dónde empieza el comercio o la persona, según el tipo: "en MERCADONA",
// "a Juan", "de ENDESA".
const MERCHANT_MARKERS: Record<BankEventKind, readonly string[]> = {
  purchase: ["en", "a"],
  bizum_out: ["a"],
  bizum_in: ["de"],
  direct_debit: ["de"],
  transfer_out: ["a"],
  income: ["de", "en"],
  unknown: ["en", "a", "de"],
};

export const MERCHANT_MAX_LENGTH = 60;
// Importes por encima de esto no son de una notificación real.
const MAX_AMOUNT = 1_000_000;
// Un postedAt futuro (reloj del móvil adelantado) o más antiguo que lo que se
// guarda se sustituye por la hora de llegada.
const MINUTE_MS = 60 * 1000;
const MAX_FUTURE_MS = 10 * MINUTE_MS;
const MAX_PAST_MS = 180 * 24 * 60 * 60 * 1000;

const SUMMARY_LABELS: Record<BankEventKind, string> = {
  purchase: "Compra",
  bizum_out: "Bizum enviado",
  bizum_in: "Bizum recibido",
  direct_debit: "Recibo",
  transfer_out: "Transferencia enviada",
  income: "Ingreso",
  unknown: "Movimiento",
};

const NUMBER = String.raw`\d[\d.,\u00a0\u202f]*\d|\d`;
const CURRENCY = String.raw`€|eur(?:os?)?(?![\p{L}\p{N}])`;
// "12,00 €", "-12,00 EUR", "12 euros" y, delante, "€12" o "EUR 12".
const AMOUNT_PATTERN = new RegExp(
  String.raw`([-−+]?)\s?(${NUMBER})\s?(?:${CURRENCY})|(?:€|eur(?![\p{L}]))\s?([-−+]?)\s?(${NUMBER})`,
  "giu",
);
const CARD_PATTERNS = [
  /(?:terminada|acabada|finalizada)\s+en\s+(\d{4})(?!\d)/iu,
  /(?:\*{1,4}|[·•]{2,4})\s?(\d{4})(?!\d)/u,
];
const CARD_STRIP_PATTERN =
  /(?:\s*con\s+(?:tu|la)\s+tarjeta)?\s*(?:(?:terminada|acabada|finalizada)\s+en\s+\d{4}(?!\d)|(?:\*{1,4}|[·•]{2,4})\s?\d{4}(?!\d))/giu;
// Fin de un comercio: puntuación, "con tu tarjeta", "en tu cuenta", una fecha
// o el saldo.
const MERCHANT_STOP =
  /\s+(?:con\s+(?:tu\s+|la\s+)?tarjeta|(?:en|a|de)\s+(?:tu|su|la)\s+cuenta|el\s+(?:d[ií]a\s+)?\d|por\s+(?:importe|valor)|saldo|desde|mediante|a\s+las\s+\d)|\s[-–—|·]\s|[.,:](?=\s|$)|[;!?()[\]|·\n\r]/iu;
// Números de cuenta (IBAN) y cualquier serie de 6 cifras o más (cuentas,
// teléfonos, referencias): no se guardan en el comercio.
const ACCOUNT_NUMBER_PATTERN = /\b[A-Z]{2}\d{2}(?:[\s-]?\d){10,30}/giu;
const LONG_NUMBER_PATTERN = /\+?\d(?:[\s.-]?\d){5,}/gu;
const BEFORE_AMOUNT_MERCHANT =
  /(?:recibo|domiciliaci[oó]n|adeudo|n[oó]mina|ingreso|abono|transferencia|bizum)\s+(?:de|del|a)\s+(.+?)\s*(?:por(?:\s+importe(?:\s+de)?)?|de|:)?\s*$/iu;

type AmountMatch = { amount: number; sign: "" | "-" | "+"; start: number; end: number };

export function parseBankNotification(
  input: BankNotificationInput,
  now: Date = new Date(),
): BankNotificationParse {
  const title = clean(input.title);
  const text = clean(input.text);
  const full = [title, text].filter(Boolean).join("\n");
  if (!full) return { ignored: "empty" };

  const folded = foldText(full);
  if (SECURITY_PHRASES.some((phrase) => hasWord(folded, phrase))) {
    return { ignored: "security" };
  }

  const { kept, removedPromotion } = withoutPromotions(full);
  const amounts = findAmounts(kept);
  const transaction = amounts.find((match) => !isBalanceAmount(kept, match, amounts));
  if (!transaction) return { ignored: removedPromotion ? "promotion" : "no_amount" };

  const bank = detectBank(input);
  const rule = matchKindRule(foldText(kept), bank);
  if (!rule) return { ignored: removedPromotion ? "promotion" : "no_keyword" };

  const direction: BankEventDirection =
    rule.direction ?? (transaction.sign === "+" ? "in" : "out");
  const clearDirection = rule.direction !== null || transaction.sign !== "";
  const balance = amounts.find(
    (match) => match.start > transaction.start && isBalanceAmount(kept, match, amounts),
  ) ?? amounts.find((match) => isBalanceAmount(kept, match, amounts));
  const merchant = extractMerchant(kept, transaction, rule.kind);
  const occurredAt = resolvePostedAt(input.postedAt, now);

  return {
    bank,
    kind: rule.kind,
    direction,
    amount: transaction.amount,
    merchant,
    cardLast4: extractCardLast4(full),
    reportedBalance: balance ? signed(balance) : null,
    occurredAt: occurredAt.toISOString(),
    status: rule.kind !== "unknown" && clearDirection ? "new" : "needs_review",
    dedupeKey: bankNotificationDedupeKey(bank, full, input.postedAt, now),
    nearbyDedupeKeys: postedAtFromInput(input.postedAt, now)
      ? []
      : [bankNotificationDedupeKey(bank, full, null, new Date(now.getTime() - MINUTE_MS))],
    summary: buildBankEventSummary({ kind: rule.kind, amount: transaction.amount, merchant }),
  };
}

export function isIgnoredBankNotification(
  parsed: BankNotificationParse,
): parsed is { ignored: BankNotificationIgnoreReason } {
  return "ignored" in parsed;
}

// "Compra 12,00 € · MERCADONA". Las etiquetas por defecto son las del banco
// (en español); la interfaz pasa las de su idioma.
export function buildBankEventSummary(
  { kind, amount, merchant }: { kind: BankEventKind; amount: number; merchant: string | null },
  labels: Record<BankEventKind, string> = SUMMARY_LABELS,
) {
  const base = `${labels[kind]} ${formatCurrency(amount)}`;
  return merchant ? `${base} · ${merchant}` : base;
}

export function detectBank(input: Pick<BankNotificationInput, "app" | "package">): BankSource {
  const source = foldText(`${input.app ?? ""} ${input.package ?? ""}`);
  const entries = Object.entries(BANK_APP_NAMES) as Array<
    [Exclude<BankSource, "other">, readonly string[]]
  >;
  return entries.find(([, names]) => names.some((name) => source.includes(name)))?.[0] ?? "other";
}

// Clave de duplicado: banco, texto normalizado y minuto en que se publicó.
// MacroDroid puede disparar dos veces la misma notificación. No es un hash
// criptográfico: solo distingue notificaciones de un mismo usuario.
export function bankNotificationDedupeKey(
  bank: BankSource,
  text: string,
  postedAt: BankNotificationInput["postedAt"],
  now: Date = new Date(),
) {
  const minute = resolvePostedAt(postedAt, now).toISOString().slice(0, 16);
  const normalized = foldText(text).replace(/\s+/g, " ");
  return `${bank}:${hash53(`${bank}|${normalized}|${minute}`, 1)}${hash53(normalized, 2)}`;
}

export function resolvePostedAt(value: BankNotificationInput["postedAt"], now: Date): Date {
  return postedAtFromInput(value, now) ?? now;
}

// La hora de publicación si es válida y razonable; null si no.
function postedAtFromInput(value: BankNotificationInput["postedAt"], now: Date): Date | null {
  const parsed = parsePostedAt(value);
  if (!parsed) return null;
  const offset = parsed.getTime() - now.getTime();
  return offset > MAX_FUTURE_MS || offset < -MAX_PAST_MS ? null : parsed;
}

function parsePostedAt(value: BankNotificationInput["postedAt"]): Date | null {
  if (value === null || value === undefined || value === "") return null;
  const text = String(value).trim();
  if (/^\d{10}$/.test(text)) return new Date(Number(text) * 1000);
  if (/^\d{13}$/.test(text)) return new Date(Number(text));
  // Solo ISO 8601: "05/12/2026" se leería al estilo de EE. UU.
  if (!/^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}/.test(text)) return null;
  const date = new Date(text);
  return Number.isNaN(date.getTime()) ? null : date;
}

// Espacios dobles y saltos de línea dentro del título o del texto cuentan como
// un espacio: Android parte las notificaciones largas en varias líneas.
function clean(value: string | null | undefined) {
  return (value ?? "").replace(/\s+/gu, " ").trim();
}

// Quita las frases de publicidad y dice si había alguna. "¡" y "¿" también
// empiezan una frase: "Has pagado 30 € en ZARA, ¡fracciónala!" conserva la
// compra.
function withoutPromotions(text: string) {
  const sentences = text.split(/(?<=[.!?])\s+|\n+|(?=[¡¿])/u).filter((sentence) => sentence.trim());
  const kept = sentences.filter(
    (sentence) => !PROMOTION_PHRASES.some((phrase) => hasWord(foldText(sentence), phrase)),
  );
  return { kept: kept.join("\n"), removedPromotion: kept.length !== sentences.length };
}

function findAmounts(text: string): AmountMatch[] {
  return [...text.matchAll(AMOUNT_PATTERN)].flatMap((match) => {
    const sign = normalizeSign(match[1] ?? match[3] ?? "");
    const amount = parseMoneyInput(match[2] ?? match[4] ?? "");
    if (amount === null || amount <= 0 || amount > MAX_AMOUNT) return [];
    const start = match.index ?? 0;
    return [{ amount, sign, start, end: start + match[0].length }];
  });
}

function normalizeSign(value: string): AmountMatch["sign"] {
  if (value === "-" || value === "−") return "-";
  return value === "+" ? "+" : "";
}

function signed(match: AmountMatch) {
  return match.sign === "-" ? -match.amount : match.amount;
}

// Un importe es un saldo si justo delante dice "saldo", "saldo disponible:",
// "saldo actual de"…, sin otro importe en medio.
function isBalanceAmount(text: string, match: AmountMatch, all: AmountMatch[]) {
  const previousEnd = Math.max(
    0,
    ...all.filter((other) => other.end <= match.start).map((other) => other.end),
  );
  const before = foldText(text.slice(Math.max(previousEnd, match.start - 60), match.start));
  const phrase = `(?:${BALANCE_PHRASES.join("|")})`;
  const modifiers = `(?:\\s+(?:${BALANCE_MODIFIERS.join("|")})\\.?)*`;
  const connectors = `(?:\\s+(?:${BALANCE_CONNECTORS.join("|")}))*`;
  return new RegExp(`(?:^|[^\\p{L}])${phrase}${modifiers}${connectors}\\s*[:=]?\\s*$`, "u").test(
    before,
  );
}

function matchKindRule(folded: string, bank: BankSource): BankKindRule | null {
  const rules = [...BANK_KIND_RULES[bank], ...COMMON_KIND_RULES];
  return (
    rules.find(
      (rule) =>
        (rule.requires ?? []).every((phrase) => hasWord(folded, phrase)) &&
        rule.phrases.some((phrase) => hasWord(folded, phrase)),
    ) ?? null
  );
}

function extractCardLast4(text: string) {
  for (const pattern of CARD_PATTERNS) {
    const match = pattern.exec(text);
    if (match) return match[1];
  }
  return null;
}

// Comercio o persona: lo que sigue al importe tras "en", "a" o "de" (según el
// tipo) o, si no hay, lo que va delante en "Recibo de ENDESA por 45 €".
function extractMerchant(text: string, amount: AmountMatch, kind: BankEventKind) {
  const sentenceEnd = text.slice(amount.end).search(/\n/u);
  const after = text
    .slice(amount.end, sentenceEnd === -1 ? undefined : amount.end + sentenceEnd)
    .replace(CARD_STRIP_PATTERN, " ");
  const markers = MERCHANT_MARKERS[kind].join("|");
  // "a las 14:30" es una hora, no un comercio.
  const markerPattern = new RegExp(`(?:^|\\s)(?:${markers})\\s+(?!las?\\s+\\d)`, "giu");
  for (const match of after.matchAll(markerPattern)) {
    const merchant = cutMerchant(after.slice((match.index ?? 0) + match[0].length));
    if (merchant) return merchant;
  }

  const sentenceStart = text.slice(0, amount.start).lastIndexOf("\n") + 1;
  const before = text.slice(sentenceStart, amount.start).replace(CARD_STRIP_PATTERN, " ");
  const beforeMatch = BEFORE_AMOUNT_MERCHANT.exec(before);
  return beforeMatch ? cutMerchant(beforeMatch[1]) : null;
}

function cutMerchant(value: string) {
  const stop = value.search(MERCHANT_STOP);
  const merchant = (stop === -1 ? value : value.slice(0, stop))
    .replace(ACCOUNT_NUMBER_PATTERN, " ")
    .replace(LONG_NUMBER_PATTERN, " ")
    .replace(/\s+/g, " ")
    .replace(/^[\s"'«]+|[\s"'».,:;-]+$/gu, "")
    .trim()
    .slice(0, MERCHANT_MAX_LENGTH)
    .trim();
  // Solo cifras o signos no es un comercio (una hora, un código), ni "tu
  // cuenta" en "Ingreso de 1.500 € en tu cuenta".
  if (!/\p{L}/u.test(merchant) || /^(?:tu|su)\s/u.test(foldText(merchant))) return null;
  return merchant;
}

// cyrb53: hash rápido de 53 bits, en hexadecimal de 14 caracteres.
function hash53(value: string, seed: number) {
  let h1 = 0xdeadbeef ^ seed;
  let h2 = 0x41c6ce57 ^ seed;
  for (let index = 0; index < value.length; index += 1) {
    const code = value.charCodeAt(index);
    h1 = Math.imul(h1 ^ code, 2654435761);
    h2 = Math.imul(h2 ^ code, 1597334677);
  }
  h1 = Math.imul(h1 ^ (h1 >>> 16), 2246822507) ^ Math.imul(h2 ^ (h2 >>> 13), 3266489909);
  h2 = Math.imul(h2 ^ (h2 >>> 16), 2246822507) ^ Math.imul(h1 ^ (h1 >>> 13), 3266489909);
  return (4294967296 * (2097151 & h2) + (h1 >>> 0)).toString(16).padStart(14, "0");
}
