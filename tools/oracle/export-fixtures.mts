import { mkdirSync, writeFileSync } from "node:fs";
import { join } from "node:path";
import {
  buildDateWithDay,
  daysBetween,
  estimateChargeDate,
  isValidDateOnly,
  normalizeDateOnly,
} from "@/domain/calendar";
import {
  easterSunday,
  isBankBusinessDay,
  nextBankBusinessDay,
  spanishBankHolidays,
} from "@/domain/holidays";
import {
  generateOccurrences,
  generateTemplateDates,
  isPausedOn,
  templateAmountOn,
} from "@/domain/recurrence";
import {
  addMonthId,
  periodIdOf,
  periodRange,
  periodStart,
  resolveBudgetCycle,
} from "@/domain/budget-cycle";
import {
  buildMonthContext,
  buildMonthPlan,
  buildPaydayOutlook,
  canMoveOccurrence,
  occurrenceMoveRange,
  selectCarryOverOccurrences,
} from "@/domain/budget-month";
import { buildChargeHistory, buildPriceHistory, suggestedPaidAmount } from "@/domain/amount-history";
import {
  buildMonthlyMoneyPlan,
  generateStoreOccurrences,
  occurrencesDueBetween,
} from "@/domain/finance";
import { dedupeOverrides, pickWinningOverride } from "@/domain/overrides";
import {
  buildMonthCloseNotice,
  buildOccurrenceReminders,
  buildPaydayNotice,
  countAttentionOccurrences,
} from "@/domain/reminder-schedule";
import { parseCaptureTextLocally } from "@/domain/parser";
import { resolveCaptureCommand } from "@/domain/capture-commands";
import { normalizeExpenseStore } from "@/data/persistence/store-normalization";
import { mergeExpenseStores } from "@/data/persistence/local-store";
import { replaceStoreContents } from "@/stores/app/backup-commands";
import { reconcileOrphanOverrides } from "@/stores/app/occurrence-overrides";
import { csvToStore, storeToCsv } from "@/data/persistence/store-csv";
import { buildLargeUpcomingBills, buildProvisionPlan } from "@/features/plan/lib/bill-forecast";
import { buildRecurringCostInsights } from "@/features/plan/lib/recurring-costs";
import { buildMonthSummary } from "@/features/plan/lib/month-summary";
import type { ExpenseStore, ExpenseTemplate } from "@/domain/types";

const outDir = join(process.cwd(), "android/core/src/test/resources/golden");
mkdirSync(outDir, { recursive: true });

function writeJson(name: string, data: unknown) {
  writeFileSync(join(outDir, name), JSON.stringify(data, null, 2) + "\n", "utf8");
}

// 1. Holidays & Calendar
const holidaysYears = [2024, 2025, 2026, 2027, 2028, 2029, 2030];
const holidayDatesToCheck = [
  "2026-01-01",
  "2026-01-06",
  "2026-04-02", // Jueves Santo 2026
  "2026-04-03", // Viernes Santo 2026
  "2026-04-06", // Lunes de Pascua 2026
  "2026-05-01",
  "2026-08-15",
  "2026-10-12",
  "2026-10-31", // sábado
  "2026-11-01", // domingo
  "2026-12-06",
  "2026-12-08",
  "2026-12-25",
  "2026-12-26",
  "2026-12-28",
];
writeJson("holidays.json", {
  easter: Object.fromEntries(holidaysYears.map((y) => [String(y), easterSunday(y)])),
  byYear: Object.fromEntries(holidaysYears.map((y) => [String(y), spanishBankHolidays(y)])),
  checks: holidayDatesToCheck.map((d) => ({
    date: d,
    isBusinessDay: isBankBusinessDay(d),
    nextBusinessDay: nextBankBusinessDay(d),
    estimateEs: estimateChargeDate(d, "es"),
    estimateEn: estimateChargeDate(d, "en"),
  })),
  normalizeDateOnly: [
    ["2026-02-31", normalizeDateOnly("2026-02-31") ?? null],
    ["2024-02-29", normalizeDateOnly("2024-02-29") ?? null],
    ["2026-11-31T15:30:00Z", normalizeDateOnly("2026-11-31T15:30:00Z") ?? null],
    ["2026-13-01", normalizeDateOnly("2026-13-01") ?? null],
    ["invalid", normalizeDateOnly("invalid") ?? null],
    ["2026-04-15", normalizeDateOnly("2026-04-15") ?? null],
  ],
  daysBetween: [
    ["2026-01-01", "2026-12-31", daysBetween("2026-01-01", "2026-12-31")],
    ["2026-03-28", "2026-03-30", daysBetween("2026-03-28", "2026-03-30")],
    ["2026-10-24", "2026-10-26", daysBetween("2026-10-24", "2026-10-26")],
  ],
  isValidDateOnly: [
    ["2026-02-28", isValidDateOnly("2026-02-28")],
    ["2026-02-29", isValidDateOnly("2026-02-29")],
    ["2024-02-29", isValidDateOnly("2024-02-29")],
  ],
  buildDateWithDay: [
    ["2026-02-01", 31, buildDateWithDay(new Date(2026, 1, 1), 31).toISOString().slice(0, 10)],
    ["2024-02-01", 31, buildDateWithDay(new Date(2024, 1, 1), 31).toISOString().slice(0, 10)],
    ["2026-04-01", 31, buildDateWithDay(new Date(2026, 3, 1), 31).toISOString().slice(0, 10)],
  ],
});

// 2. Base synthetic store used across multiple fixtures
const baseTemplates: ExpenseTemplate[] = [
  {
    id: "exp-rent",
    userId: "user-1",
    name: "Alquiler",
    description: "Piso",
    amount: 850,
    currency: "EUR",
    categoryId: "cat-casa",
    startDate: "2026-01-01",
    dueDay: 1,
    recurrence: { frequency: "monthly" },
    reminder: { enabled: true, daysBeforeCharge: 3 },
    active: true,
    createdAt: "2026-01-01T10:00:00.000Z",
    updatedAt: "2026-01-01T10:00:00.000Z",
  },
  {
    id: "exp-power",
    userId: "user-1",
    name: "Luz",
    description: "Recibo bimestral/mensual variable",
    amount: 60,
    currency: "EUR",
    categoryId: "cat-casa",
    startDate: "2026-01-01",
    dueDay: 31,
    recurrence: { frequency: "monthly" },
    amountChanges: [
      { from: "2026-03-01", amount: 65 },
      { from: "2026-06-01", amount: 72.5 },
    ],
    active: true,
    createdAt: "2026-01-01T10:00:00.000Z",
    updatedAt: "2026-06-01T10:00:00.000Z",
  },
  {
    id: "exp-gym",
    userId: "user-1",
    name: "Gimnasio",
    description: "",
    amount: 39.9,
    currency: "EUR",
    categoryId: "cat-deporte",
    startDate: "2026-01-01",
    dueDay: 15,
    recurrence: { frequency: "monthly" },
    pauses: [{ from: "2026-08-01", to: "2026-08-31" }],
    active: true,
    createdAt: "2026-01-01T10:00:00.000Z",
    updatedAt: "2026-07-15T10:00:00.000Z",
  },
  {
    id: "exp-insurance",
    userId: "user-1",
    name: "Seguro coche",
    description: "Todo riesgo",
    amount: 480,
    currency: "EUR",
    categoryId: "cat-vehiculo",
    startDate: "2026-01-01",
    dueDay: 10,
    recurrence: { frequency: "yearly", annualMonth: 5 },
    active: true,
    createdAt: "2026-01-01T10:00:00.000Z",
    updatedAt: "2026-01-01T10:00:00.000Z",
  },
  {
    id: "exp-water",
    userId: "user-1",
    name: "Agua",
    description: "",
    amount: 45,
    currency: "EUR",
    categoryId: "cat-casa",
    startDate: "2026-01-01",
    dueDay: 20,
    recurrence: { frequency: "quarterly" },
    active: true,
    createdAt: "2026-01-01T10:00:00.000Z",
    updatedAt: "2026-01-01T10:00:00.000Z",
  },
  {
    id: "exp-netflix",
    userId: "user-1",
    name: "Netflix",
    description: "",
    amount: 12.99,
    currency: "EUR",
    categoryId: "cat-subs",
    startDate: "2026-01-01",
    dueDay: 12,
    recurrence: { frequency: "monthly" },
    endDate: "2026-10-31",
    active: true,
    createdAt: "2026-01-01T10:00:00.000Z",
    updatedAt: "2026-01-01T10:00:00.000Z",
  },
  {
    id: "exp-weekly",
    userId: "user-1",
    name: "Clases inglés",
    description: "",
    amount: 25,
    currency: "EUR",
    categoryId: "cat-edu",
    startDate: "2026-09-07",
    dueDay: 7,
    recurrence: { frequency: "custom", interval: 1, unit: "week" },
    active: true,
    createdAt: "2026-09-01T10:00:00.000Z",
    updatedAt: "2026-09-01T10:00:00.000Z",
  },
  {
    id: "exp-once",
    userId: "user-1",
    name: "ITV",
    description: "",
    amount: 54.2,
    currency: "EUR",
    categoryId: "cat-vehiculo",
    startDate: "2026-11-18",
    dueDay: 18,
    recurrence: { frequency: "once" },
    active: true,
    createdAt: "2026-10-01T10:00:00.000Z",
    updatedAt: "2026-10-01T10:00:00.000Z",
  },
];

const baseStore: ExpenseStore = {
  schemaVersion: 3,
  categories: [
    { id: "cat-casa", userId: "user-1", name: "Casa", icon: "Home", tone: "green", updatedAt: "2026-01-01T10:00:00.000Z" },
    { id: "cat-deporte", userId: "user-1", name: "Deporte", icon: "Dumbbell", tone: "green", updatedAt: "2026-01-01T10:00:00.000Z" },
    { id: "cat-vehiculo", userId: "user-1", name: "Vehiculo", icon: "Car", tone: "orange", updatedAt: "2026-01-01T10:00:00.000Z" },
    { id: "cat-subs", userId: "user-1", name: "Suscripciones", icon: "Sparkles", tone: "violet", updatedAt: "2026-01-01T10:00:00.000Z" },
    { id: "cat-edu", userId: "user-1", name: "Educacion/Trabajo", icon: "BriefcaseBusiness", tone: "blue", updatedAt: "2026-01-01T10:00:00.000Z" },
  ],
  templates: baseTemplates,
  overrides: [
    {
      id: "ovr:exp-rent:2026-10-01",
      userId: "user-1",
      templateId: "exp-rent",
      occurrenceDate: "2026-10-01",
      status: "paid",
      paidAt: "2026-10-01T09:00:00.000Z",
      amountPaid: 850,
      updatedAt: "2026-10-01T09:00:00.000Z",
      statusUpdatedAt: "2026-10-01T09:00:00.000Z",
    },
    {
      id: "ovr:exp-power:2026-09-30",
      userId: "user-1",
      templateId: "exp-power",
      occurrenceDate: "2026-09-30",
      status: "paid",
      paidAt: "2026-09-30T11:00:00.000Z",
      amountPaid: 68.4,
      updatedAt: "2026-09-30T11:00:00.000Z",
      statusUpdatedAt: "2026-09-30T11:00:00.000Z",
    },
    {
      id: "ovr:exp-power:2026-08-31",
      userId: "user-1",
      templateId: "exp-power",
      occurrenceDate: "2026-08-31",
      status: "paid",
      paidAt: "2026-08-31T11:00:00.000Z",
      amountPaid: 74.1,
      updatedAt: "2026-08-31T11:00:00.000Z",
      statusUpdatedAt: "2026-08-31T11:00:00.000Z",
    },
    {
      id: "ovr:exp-gym:2026-10-15",
      userId: "user-1",
      templateId: "exp-gym",
      occurrenceDate: "2026-10-15",
      dueDate: "2026-10-18",
      status: "due",
      updatedAt: "2026-10-05T10:00:00.000Z",
      statusUpdatedAt: "1970-01-01T00:00:00.000Z",
    },
    {
      id: "ovr:exp-netflix:2026-10-12",
      userId: "user-1",
      templateId: "exp-netflix",
      occurrenceDate: "2026-10-12",
      status: "skipped",
      updatedAt: "2026-10-02T10:00:00.000Z",
      statusUpdatedAt: "2026-10-02T10:00:00.000Z",
    },
  ],
  occurrenceRecords: [],
  finance: {
    incomeEvents: [
      {
        id: "evt-1",
        userId: "user-1",
        name: "Bizum cena",
        amount: 35.5,
        currency: "EUR",
        receivedAt: "2026-10-06",
        createdAt: "2026-10-06T12:00:00.000Z",
        updatedAt: "2026-10-06T12:00:00.000Z",
      },
    ],
    monthlySalary: {
      "2026-01": { amount: 2200, dayOfMonth: 28, updatedAt: "2026-01-01T00:00:00.000Z" },
      "2026-10": { amount: 2400, dayOfMonth: 28, onlyThisMonth: true, updatedAt: "2026-10-01T00:00:00.000Z" },
    },
    monthlySavingsTargets: {
      "2026-01": { amount: 300, updatedAt: "2026-01-01T00:00:00.000Z" },
    },
    monthlySavingsContributions: {
      "2026-10": {
        id: "saving:2026-10",
        userId: "user-1",
        monthId: "2026-10",
        amount: 200,
        transferredAt: "2026-10-02",
        source: "manual",
        createdAt: "2026-10-02T09:00:00.000Z",
        updatedAt: "2026-10-02T09:00:00.000Z",
      },
    },
    salaryExtraPays: {
      "2026-01": { months: [6, 12], updatedAt: "2026-01-01T00:00:00.000Z" },
    },
    balanceCheckins: {
      "2026-10-01": { amount: 1850.25, updatedAt: "2026-10-01T08:00:00.000Z" },
    },
  },
  deleted: {
    categories: [],
    templates: [],
    overrides: [],
    incomeEvents: [],
    occurrenceRecords: [],
    savingsContributions: [],
    monthlySalary: [],
  },
  preferences: {
    theme: "vice-afterglow",
    language: "es",
    reminders: {
      defaultEnabled: true,
      defaultDaysBefore: 3,
      longCycleDaysBefore: 14,
      onChargeDay: true,
      askIfCharged: true,
      monthClose: true,
      payday: true,
      pushHour: 8,
      timeZone: "Atlantic/Canary",
      updatedAt: "2026-10-01T08:00:00.000Z",
    },
  },
};

// 2. Recurrence
writeJson("recurrence.json", {
  templateDates: baseTemplates.map((t) => ({
    id: t.id,
    dates: generateTemplateDates(t, "2026-01-01", "2026-12-31"),
  })),
  amountOn: [
    { date: "2026-02-28", amount: templateAmountOn(baseTemplates[1], "2026-02-28") },
    { date: "2026-03-01", amount: templateAmountOn(baseTemplates[1], "2026-03-01") },
    { date: "2026-05-31", amount: templateAmountOn(baseTemplates[1], "2026-05-31") },
    { date: "2026-06-01", amount: templateAmountOn(baseTemplates[1], "2026-06-01") },
  ],
  isPausedOn: [
    ["2026-07-31", isPausedOn(baseTemplates[2].pauses, "2026-07-31")],
    ["2026-08-15", isPausedOn(baseTemplates[2].pauses, "2026-08-15")],
    ["2026-09-01", isPausedOn(baseTemplates[2].pauses, "2026-09-01")],
  ],
  occurrencesOctToDec: generateOccurrences(
    baseTemplates,
    baseStore.overrides,
    "2026-10-01",
    "2026-12-31",
    "es",
  ).map((o) => ({
    id: o.id,
    templateId: o.template.id,
    occurrenceDate: o.occurrenceDate,
    dueDate: o.dueDate,
    estimatedChargeDate: o.estimatedChargeDate,
    status: o.status,
    amount: o.template.amount,
  })),
  rruleExample: generateTemplateDates(
    {
      startDate: "2026-01-01",
      dueDay: 10,
      recurrence: { frequency: "rrule", rrule: "DTSTART:20260101T000000Z\nFREQ=MONTHLY;INTERVAL=2" },
    },
    "2026-01-01",
    "2026-12-31",
  ),
});

// 3. Budget Cycle & Month & Insights
const paydayStore: ExpenseStore = {
  ...baseStore,
  finance: {
    ...baseStore.finance,
    budgetCycle: { anchor: "payday", updatedAt: "2026-01-01T00:00:00.000Z" },
  },
};
const paydayCycle = resolveBudgetCycle(paydayStore.finance);
const calendarCycle = resolveBudgetCycle(baseStore.finance);
const todayStr = "2026-10-14";
const todayDate = new Date("2026-10-14T12:00:00.000Z");

writeJson("budget_cycle_and_month.json", {
  baseStore,
  today: todayStr,
  addMonthId: [
    ["2026-12", 1, addMonthId("2026-12", 1)],
    ["2026-01", -1, addMonthId("2026-01", -1)],
    ["2026-10", 3, addMonthId("2026-10", 3)],
  ],
  calendarPeriods: ["2026-02", "2026-10", "2026-11", "2026-12"].map((m) => ({
    monthId: m,
    range: periodRange(m, calendarCycle),
  })),
  paydayPeriods: ["2026-02", "2026-03", "2026-10", "2026-11", "2026-12"].map((m) => ({
    monthId: m,
    start: periodStart(m, paydayCycle),
    range: periodRange(m, paydayCycle),
  })),
  paydayPeriodIdOf: ["2026-10-27", "2026-10-28", "2026-11-27", "2026-11-28"].map((d) => ({
    date: d,
    monthId: periodIdOf(d, paydayCycle),
  })),
  monthPlanOct: buildMonthPlan(baseStore, "2026-10", { today: todayStr, language: "es" }),
  monthPlanNov: buildMonthPlan(baseStore, "2026-11", { today: todayStr, language: "es" }),
  monthPlanDec: buildMonthPlan(baseStore, "2026-12", { today: todayStr, language: "es" }),
  monthPlanOctPayday: buildMonthPlan(paydayStore, "2026-10", { today: todayStr, language: "es" }),
  monthContext: buildMonthContext(baseStore, todayStr, "es"),
  paydayOutlook: (() => {
    const o = buildPaydayOutlook(baseStore, todayStr, "es");
    return o ? { payday: o.payday, daysUntil: o.daysUntil, total: o.total, itemIds: o.items.map((i) => i.id) } : null;
  })(),
  moveRangeCalendar: occurrenceMoveRange("2026-10", calendarCycle, todayStr),
  moveRangePayday: occurrenceMoveRange("2026-11", paydayCycle, "2026-10-29"),
  canMoveCheck: occurrencesDueBetween(baseStore, "2026-09-01", "2026-10-31", "es").map((o) => ({
    id: o.id,
    canMove: canMoveOccurrence(o, "2026-10", calendarCycle, todayStr),
  })),
  carryOverOct: selectCarryOverOccurrences(baseStore, todayDate, "es", "2026-10", calendarCycle).map((o) => o.id),
  suggestedPower: suggestedPaidAmount(baseStore, "exp-power", "2026-10-31", "es"),
  chargeHistoryPower: buildChargeHistory(baseStore, "exp-power", todayStr, { limit: 4 }).map((c) => ({
    id: c.occurrence.id,
    planned: c.planned,
    paid: c.paid,
    difference: c.difference,
  })),
  priceHistoryPower: buildPriceHistory(baseStore, "exp-power", todayStr, { limit: 6 }),
  largeBills: buildLargeUpcomingBills(baseStore, { today: todayStr, language: "es" }),
  provision: (() => {
    const p = buildProvisionPlan(baseStore, { monthId: "2026-10", cycle: calendarCycle, language: "es" });
    return {
      monthlyToSetAside: p.monthlyToSetAside,
      monthlyTotal: p.monthlyTotal,
      annualTotal: p.annualTotal,
      items: p.items.map((i) => ({ id: i.template.id, annual: i.annual, monthly: i.monthly, next: i.next })),
    };
  })(),
  recurringCosts: (() => {
    const c = buildRecurringCostInsights(baseStore, { monthId: "2026-10", cycle: calendarCycle, language: "es" });
    return {
      annualTotal: c.annualTotal,
      monthlyAverage: c.monthlyAverage,
      salaryShare: c.salaryShare,
      categories: c.categories.map((cat) => ({
        categoryId: cat.categoryId,
        annual: cat.annual,
        monthly: cat.monthly,
        share: cat.share,
      })),
    };
  })(),
  monthSummaryOct: buildMonthSummary(baseStore, "2026-10", { today: todayDate, cycle: calendarCycle, language: "es" }),
  moneyPlanSingle: buildMonthlyMoneyPlan({
    monthDate: new Date(2026, 9, 1),
    finance: baseStore.finance,
    occurrences: generateStoreOccurrences(baseStore, "2026-10-01", "2026-10-31", "es"),
    today: todayDate,
    activeMonthId: "2026-10",
  }),
});

// 4. Normalization, Merge & Overrides
const cloudCopy: ExpenseStore = {
  ...baseStore,
  templates: [
    ...baseStore.templates.slice(0, 2),
    {
      ...baseStore.templates[2],
      amount: 42,
      updatedAt: "2026-10-10T12:00:00.000Z",
    },
  ],
  overrides: [
    {
      id: "ovr:exp-rent:2026-10-01",
      userId: "user-1",
      templateId: "exp-rent",
      occurrenceDate: "2026-10-01",
      dueDate: "2026-10-03",
      status: "due",
      updatedAt: "2026-10-04T10:00:00.000Z",
      statusUpdatedAt: "1970-01-01T00:00:00.000Z",
    },
  ],
  finance: {
    ...baseStore.finance,
    balanceAccounts: {
      "acc-1": {
        name: "BBVA Recibos",
        role: "bills",
        order: 1,
        bankSource: "bbva",
        cardLast4: "4321",
        createdAt: "2026-09-01T00:00:00.000Z",
        updatedAt: "2026-09-01T00:00:00.000Z",
      },
    },
    // @ts-expect-error testing unknown future field passthrough
    futureFlag: { enabled: true },
  },
};
const localCopyWithUnknown: Record<string, unknown> = {
  ...baseStore,
  futureRootField: "keep-me",
  bankMovements: [{ id: "legacy-should-be-dropped" }],
  finance: {
    ...baseStore.finance,
    balanceAccounts: {
      "acc-1": {
        name: "BBVA",
        role: "bills",
        order: 1,
        deletedAt: "2026-10-02T00:00:00.000Z",
        createdAt: "2026-09-01T00:00:00.000Z",
        updatedAt: "2026-10-02T00:00:00.000Z",
      },
    },
  },
};
const normalizedLocal = normalizeExpenseStore(localCopyWithUnknown, todayDate);
const merged = mergeExpenseStores(normalizedLocal, cloudCopy);
const replaced = replaceStoreContents(baseStore, cloudCopy, { scope: "all", now: todayDate });
const orphanStore: ExpenseStore = {
  ...baseStore,
  templates: baseStore.templates.map((t) =>
    t.id === "exp-rent" ? { ...t, dueDay: 5, updatedAt: "2026-10-08T00:00:00.000Z" } : t,
  ),
};
const reconciled = reconcileOrphanOverrides(orphanStore, todayDate);

writeJson("normalization_and_merge.json", {
  overrideWin: pickWinningOverride(baseStore.overrides[0], cloudCopy.overrides[0]),
  deduped: dedupeOverrides([baseStore.overrides[0], cloudCopy.overrides[0]]),
  rawLocalWithUnknown: localCopyWithUnknown,
  cloudCopy,
  normalizedLocal,
  mergedTemplateIds: merged.templates.map((t) => t.id),
  mergedGymAmount: merged.templates.find((t) => t.id === "exp-gym")?.amount ?? null,
  mergedRentOverride: merged.overrides.find((o) => o.templateId === "exp-rent" && o.occurrenceDate === "2026-10-01") ?? null,
  mergedAccountDeleted: Boolean(merged.finance.balanceAccounts?.["acc-1"]?.deletedAt),
  mergedHasRootUnknown: (merged as Record<string, unknown>).futureRootField === "keep-me",
  mergedHasFinanceUnknown: (merged.finance as Record<string, unknown>).futureFlag !== undefined,
  mergedHasBankMovements: "bankMovements" in merged,
  replacedTemplateIds: replaced.templates.map((t) => t.id),
  replacedDeletedTemplates: replaced.deleted?.templates ?? [],
  reconciledRentOverrides: reconciled.overrides.filter((o) => o.templateId === "exp-rent"),
});

// 5. Parser & Capture Commands (ES + EN)
const parserInputs = [
  "Netflix 12,99 el 5",
  "Seguro del coche 420 al año en marzo",
  "Gimnasio 35 al mes el día 1 y Spotify 10,99",
  "Luz y gas 80 y Agua 25 cada dos meses",
  "Marca la luz pagada 71,20",
  "Salta el gimnasio este mes",
  "Mueve Netflix al 10",
  "Car insurance 420 yearly in March",
  "Gym 35 monthly on the 1st and Spotify 10.99",
  "Mark rent paid 850",
  "Skip gym this month",
  "Move Netflix to the 10th",
  "ITV 54,20 puntual el 18/11",
  "Paga extra 1000 en junio",
];
writeJson("parser_and_commands.json", {
  today: todayStr,
  cases: parserInputs.map((input) => ({
    input,
    result: parseCaptureTextLocally(input, { today: todayStr }),
  })),
  resolvedCommands: [
    "Marca la luz pagada 71,20",
    "Salta el gimnasio este mes",
    "Mueve Netflix al 10",
  ].map((input) => {
    const parsed = parseCaptureTextLocally(input, { today: todayStr });
    return {
      input,
      resolved: parsed.commands.map((cmd) => {
        const r = resolveCaptureCommand(cmd, baseStore, { today: todayStr, monthId: "2026-10", language: "es" });
        return {
          command: r.command,
          templateId: r.templateId,
          occurrenceId: r.occurrence?.id ?? null,
          amount: r.amount,
          newDueDate: r.newDueDate,
          canMoveSeries: r.canMoveSeries,
          issue: r.issue,
        };
      }),
    };
  }),
});

// 6. Reminders
writeJson("reminders.json", {
  today: "2026-10-12",
  occurrenceReminders: buildOccurrenceReminders(baseStore, new Date("2026-10-12T08:00:00.000Z"), "es").map((r) => ({
    stage: r.stage,
    occurrenceId: r.occurrence.id,
    daysUntilCharge: r.daysUntilCharge,
  })),
  monthCloseNotice: buildMonthCloseNotice(baseStore, "2026-10-29", "es"),
  paydayNotice: buildPaydayNotice(baseStore, "2026-10-28", "es"),
  attentionCount: countAttentionOccurrences(baseStore, new Date("2026-10-16T08:00:00.000Z"), "es"),
});

// 7. CSV Export / Import round-trip
const exportedCsv = storeToCsv(baseStore, { today: todayDate, language: "es" });
const reimportedCsv = csvToStore(exportedCsv, { now: todayDate, current: baseStore });
writeJson("csv_backup.json", {
  csv: exportedCsv,
  reimportedTemplateCount: reimportedCsv.store.templates.length,
  reimportedOverrideCount: reimportedCsv.store.overrides.length,
  reimportedRecordCount: reimportedCsv.store.occurrenceRecords?.length ?? 0,
  skippedRows: reimportedCsv.skippedRows,
});

console.log("GOLDEN_FIXTURES_EXPORTED_OK");
