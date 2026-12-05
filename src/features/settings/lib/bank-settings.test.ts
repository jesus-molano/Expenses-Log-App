import { describe, expect, it } from "vitest";
import { bankSettingsDescription } from "./bank-settings";
import { bankNotificationsEndpoint, macroDroidBodyTemplate, macroDroidSteps } from "./macrodroid-guide";

const status = {
  active: true,
  createdAt: "2026-12-01T10:00:00.000Z",
  lastUsedAt: null,
  alertsEnabled: true,
  alertThreshold: 0,
};

describe("bankSettingsDescription", () => {
  it("describes each state", () => {
    expect(bankSettingsDescription("signed-out", null, "es")).toBe("Requiere iniciar sesión con Google.");
    expect(bankSettingsDescription("unavailable", null, "en")).toMatch(/no Supabase/);
    expect(bankSettingsDescription("ready", { ...status, active: false }, "es")).toMatch(/^Inactivo/);
    expect(bankSettingsDescription("ready", status, "es")).toBe(
      "Activo · aún no ha llegado ningún aviso",
    );
    expect(
      bankSettingsDescription("ready", { ...status, lastUsedAt: "2026-12-05T10:30:00.000Z" }, "es"),
    ).toMatch(/^Activo · último aviso 5 dic/);
  });
});

describe("MacroDroid guide", () => {
  it("builds the absolute endpoint", () => {
    expect(bankNotificationsEndpoint("https://gastos.example.com/")).toBe(
      "https://gastos.example.com/api/bank-notifications",
    );
  });

  it("lists the steps in both languages with a JSON body to fill with magic text", () => {
    expect(macroDroidSteps("es")).toHaveLength(7);
    expect(macroDroidSteps("en").map((step) => step.text).join(" ")).toMatch(/Unrestricted/);
    expect(JSON.parse(macroDroidBodyTemplate("es"))).toEqual({
      app: "<nombre de la aplicación>",
      title: "<título de la notificación>",
      text: "<texto de la notificación>",
    });
  });
});
