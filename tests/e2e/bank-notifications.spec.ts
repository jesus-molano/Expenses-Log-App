import { expect, test, type Page, type Route } from "@playwright/test";
import { emptyStore } from "../../src/domain/seed";
import type { BankEvent } from "../../src/domain/bank-events";
import type { ExpenseStore, ExpenseTemplate } from "../../src/domain/types";

const STORAGE_KEY = "expense-log-store-v1";
const TOKEN = "e2e_token_0123456789abcdefghijklmnopqrstuvw";
const at = "2026-10-01T00:00:00.000Z";

function template(id: string, name: string, amount: number, dueDay: number): ExpenseTemplate {
  return {
    id,
    userId: "demo",
    name,
    description: "",
    amount,
    currency: "EUR",
    categoryId: "home",
    startDate: "2026-10-01",
    dueDay,
    recurrence: { frequency: "monthly" },
    active: true,
    createdAt: at,
    updatedAt: at,
  };
}

// Lunes 26 de octubre. Sabadell (recibos, notificaciones de Sabadell) tenía
// 210 € el día 25 y quedan 200 € de recibos: luz (60 €, el 28) y alquiler
// (140 €, el 30).
const store: ExpenseStore = {
  ...emptyStore,
  templates: [template("power", "Luz", 60, 28), template("rent", "Alquiler", 140, 30)],
  finance: {
    ...emptyStore.finance,
    balanceAccounts: {
      sabadell: {
        name: "Sabadell",
        role: "bills",
        order: 0,
        bankSource: "sabadell",
        createdAt: at,
        updatedAt: at,
      },
    },
    accountCheckins: { "sabadell:2026-10-25": { amount: 210, updatedAt: at } },
  },
};

function bankEvent(overrides: Partial<BankEvent>): BankEvent {
  return {
    id: "00000000-0000-4000-8000-0000000000e1",
    bank: "sabadell",
    kind: "purchase",
    direction: "out",
    amount: 12,
    merchant: "MERCADONA",
    cardLast4: null,
    reportedBalance: null,
    occurredAt: "2026-10-26T08:30:00.000Z",
    status: "applied",
    summary: "Compra 12,00 € · MERCADONA",
    accountId: "sabadell",
    createdAt: "2026-10-26T08:30:01.000Z",
    ...overrides,
  };
}

async function seed(page: Page) {
  await page.clock.setFixedTime(new Date("2026-10-26T10:00:00"));
  await page.addInitScript(
    ({ key, value }) => {
      if (window.localStorage.getItem("e2e-seeded")) return;
      window.localStorage.clear();
      window.sessionStorage.clear();
      window.localStorage.setItem(key, JSON.stringify(value));
      window.localStorage.setItem("e2e-seeded", "1");
    },
    { key: STORAGE_KEY, value: store },
  );
}

function json(route: Route, body: unknown, status = 200) {
  return route.fulfill({ status, contentType: "application/json", body: JSON.stringify(body) });
}

async function noHorizontalScroll(page: Page) {
  return page.evaluate(() => document.documentElement.scrollWidth <= window.innerWidth);
}

test("activates bank notifications: shows the URL, the token once and the MacroDroid steps, tests and revokes", async ({
  page,
}) => {
  await page.setViewportSize({ width: 360, height: 780 });
  const inactive = {
    active: false,
    createdAt: null,
    lastUsedAt: null,
    alertsEnabled: true,
    alertThreshold: 0,
  };
  let status: Record<string, unknown> = inactive;
  let testBody: unknown = null;
  let testAuthorization: string | undefined;
  await page.route("**/api/bank-notifications/events", (route) =>
    json(route, { code: "UNAUTHENTICATED" }, 401),
  );
  await page.route("**/api/bank-notifications/token", async (route) => {
    const method = route.request().method();
    if (method === "POST") {
      status = { ...inactive, active: true, createdAt: "2026-10-26T09:00:00.000Z" };
      return json(route, { ...status, token: TOKEN });
    }
    if (method === "DELETE") status = inactive;
    return json(route, status);
  });
  await page.route("**/api/bank-notifications", async (route) => {
    testAuthorization = route.request().headers().authorization;
    testBody = route.request().postDataJSON();
    return json(route, {
      dryRun: true,
      parsed: {
        bank: "sabadell",
        kind: "purchase",
        direction: "out",
        amount: 12,
        merchant: "PRUEBA MACRODROID",
        cardLast4: "0000",
        reportedBalance: 198,
        status: "new",
        summary: "Compra 12,00 € · PRUEBA MACRODROID",
      },
    });
  });
  await seed(page);
  await page.goto("/settings");

  await expect(page.getByText("Inactivo. Lee los avisos de BBVA y Sabadell con MacroDroid.")).toBeVisible();
  await page.getByRole("button", { name: "Configurar las notificaciones del banco" }).click();

  const sheet = page.getByRole("dialog", { name: "Notificaciones del banco" });
  await expect(sheet).toBeVisible();
  await expect(sheet.getByRole("heading", { name: "Cómo configurarlo en MacroDroid" })).toBeVisible();
  await expect(sheet.getByText(/Notificación recibida/)).toBeVisible();
  await expect(sheet.getByText(/Petición HTTP/)).toBeVisible();
  await expect(sheet.getByText(/Sin restricciones/)).toBeVisible();

  await sheet.getByRole("button", { name: "Activar" }).click();
  await expect(sheet.getByText("http://127.0.0.1:3100/api/bank-notifications", { exact: true })).toBeVisible();
  await expect(sheet.getByText(TOKEN, { exact: true })).toBeVisible();
  await expect(sheet.getByText(/Es como una contraseña/)).toBeVisible();
  await expect(sheet.getByRole("button", { name: "Copiar URL" })).toBeVisible();
  await expect(sheet.getByRole("button", { name: "Copiar token" })).toBeVisible();
  await expect(sheet.getByText("Activo · aún no ha llegado ningún aviso")).toBeVisible();
  await expect(sheet.getByRole("switch", { name: "Avisarme si la cuenta de recibos no llega" })).toHaveAttribute(
    "aria-checked",
    "true",
  );
  expect(await noHorizontalScroll(page)).toBe(true);

  await sheet.getByRole("button", { name: "Probar" }).click();
  await expect(sheet.getByText(/^Prueba correcta\. Leído: Compra 12,00\s€ · PRUEBA MACRODROID · Sabadell · sale dinero\.$/)).toBeVisible();
  expect(testAuthorization).toBe(`Bearer ${TOKEN}`);
  expect(testBody).toMatchObject({ dryRun: true, app: "Sabadell" });

  // Crear otro token deja sin valer el de MacroDroid: lo pregunta antes.
  await sheet.getByRole("button", { name: "Crear un token nuevo" }).click();
  const rotate = page.getByRole("alertdialog", { name: "¿Crear un token nuevo?" });
  await expect(rotate).toBeVisible();
  await rotate.getByRole("button", { name: "Cancelar" }).click();
  await expect(rotate).toHaveCount(0);
  await expect(sheet.getByText(TOKEN, { exact: true })).toBeVisible();

  await sheet.getByRole("button", { name: "Desactivar" }).click();
  const confirm = page.getByRole("alertdialog", { name: "¿Desactivar las notificaciones del banco?" });
  await expect(confirm).toBeVisible();
  await confirm.getByRole("button", { name: "Desactivar" }).click();
  await expect(sheet.getByText("Notificaciones del banco desactivadas.")).toBeVisible();
  await expect(sheet.getByText(TOKEN, { exact: true })).toHaveCount(0);
  await expect(sheet.getByRole("button", { name: "Activar" })).toBeVisible();

  // Al cerrar, la fila dice que está inactivo.
  await sheet.getByRole("button", { name: "Cerrar" }).click();
  await expect(page.getByText("Inactivo. Lee los avisos de BBVA y Sabadell con MacroDroid.")).toBeVisible();
});

test("explains that bank notifications need signing in", async ({ page }) => {
  await page.route("**/api/bank-notifications/**", (route) =>
    json(route, { code: "UNAUTHENTICATED" }, 401),
  );
  await seed(page);
  await page.goto("/settings");

  await expect(page.getByText("Requiere iniciar sesión con Google.")).toBeVisible();
  await page.getByRole("button", { name: "Configurar las notificaciones del banco" }).click();
  await expect(page.getByText(/Entra con Google en Ajustes para activarlas/)).toBeVisible();
});

test("shows the estimated balance, its movements and what needs review in Cuentas", async ({
  page,
}) => {
  await page.setViewportSize({ width: 360, height: 780 });
  const review = bankEvent({
    id: "00000000-0000-4000-8000-0000000000e2",
    bank: "bbva",
    kind: "purchase",
    amount: 25.5,
    merchant: "ZARA",
    status: "needs_review",
    accountId: null,
    occurredAt: "2026-10-26T09:00:00.000Z",
  });
  let events: BankEvent[] = [bankEvent({}), review];
  const patches: unknown[] = [];
  await page.route("**/api/bank-notifications/events", async (route) => {
    if (route.request().method() === "PATCH") {
      const change = route.request().postDataJSON() as { id: string; status: BankEvent["status"] };
      patches.push(change);
      events = events.map((event) =>
        event.id === change.id ? { ...event, status: change.status } : event,
      );
      return json(route, { event: events.find((event) => event.id === change.id) });
    }
    return json(route, { events });
  });
  await seed(page);
  await page.goto("/accounts");

  const card = page.getByRole("article", { name: "Sabadell" });
  await expect(card.getByText("Saldo estimado")).toBeVisible();
  await expect(card).toContainText(/198,00\s€/);
  await expect(card.getByText(/^Último saldo 210,00\s€ · 25 oct$/)).toBeVisible();

  const coverage = page.getByRole("group", { name: /Recibos de octubre/ });
  await expect(coverage).toContainText(/Saldo estimado 198,00\s€/);
  await expect(coverage).toContainText(/te faltan 2,00\s€/);
  await expect(coverage).toContainText("Estimado con las notificaciones del banco");

  await card.getByRole("button", { name: "Movimientos desde entonces (1)" }).click();
  const movements = card.getByRole("list", { name: "Movimientos de Sabadell desde el último saldo" });
  await expect(movements).toContainText("Compra · MERCADONA");
  await expect(movements).toContainText(/−12,00\s€/);
  await expect(movements).toContainText("Aplicado");

  const reviewSection = page.getByRole("region", { name: "Por revisar (1)" });
  await expect(reviewSection).toBeVisible();
  const item = reviewSection.getByRole("article", { name: "Compra · ZARA" });
  await expect(item).toContainText(/−25,50\s€/);
  await expect(item.getByRole("button", { name: "Cuenta: Elegir cuenta" })).toBeVisible();
  await expect(item.getByRole("button", { name: "Es un recibo" })).toBeVisible();
  expect(await noHorizontalScroll(page)).toBe(true);

  await item.getByRole("button", { name: "Ignorar" }).click();
  await expect(page.getByRole("status").filter({ hasText: "Movimiento ignorado" })).toBeVisible();
  await expect(page.getByRole("region", { name: /Por revisar/ })).toHaveCount(0);
  expect(patches).toEqual([{ id: review.id, status: "ignored" }]);
});

test("pays a bill from a transaction that needs review", async ({ page }) => {
  const review = bankEvent({
    id: "00000000-0000-4000-8000-0000000000e3",
    kind: "unknown",
    amount: 61.2,
    merchant: "CARGO SEPA",
    status: "needs_review",
    occurredAt: "2026-10-26T09:00:00.000Z",
  });
  let events: BankEvent[] = [review];
  await page.route("**/api/bank-notifications/events", async (route) => {
    if (route.request().method() === "PATCH") {
      const change = route.request().postDataJSON() as { id: string; status: BankEvent["status"] };
      events = events.map((event) =>
        event.id === change.id ? { ...event, status: change.status } : event,
      );
      return json(route, { event: events[0] });
    }
    return json(route, { events });
  });
  await seed(page);
  await page.goto("/accounts");

  await page.getByRole("button", { name: "Es un recibo" }).click();
  const sheet = page.getByRole("dialog", { name: "¿Qué recibo es?" });
  await expect(sheet).toBeVisible();
  // El recibo de importe más parecido va primero.
  await expect(sheet.getByRole("button").nth(1)).toContainText("Luz");
  await sheet.getByRole("button", { name: /Luz/ }).click();

  await expect(page.getByRole("status").filter({ hasText: /Luz pagado con 61,20\s€/ })).toBeVisible();
  // Ya no queda la luz por pagar: 210 − 61,20 frente a los 140 del alquiler.
  await expect(page.getByRole("group", { name: /Recibos de octubre/ })).toContainText(
    /quedan 140,00\s€ por pagar/,
  );
});
