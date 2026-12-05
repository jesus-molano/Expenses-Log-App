"use client";

import { useState } from "react";
import { Landmark } from "lucide-react";
import { Button } from "@/components/ui/Button";
import type { AppLanguage } from "@/domain/types";
import { t } from "@/shared/i18n";
import { useBankNotificationSettings } from "../../hooks/use-bank-notification-settings";
import { bankSettingsDescription } from "../../lib/bank-settings";
import { SettingRow } from "../SettingRow";
import { BankNotificationsSheet } from "./BankNotificationsSheet";

// Ajustes > Notificaciones del banco: estado y la hoja para activarlas con
// MacroDroid.
export function BankNotificationsRow({ language }: { language: AppLanguage }) {
  const settings = useBankNotificationSettings(language);
  const [open, setOpen] = useState(false);

  return (
    <>
      <SettingRow
        icon={<Landmark size={18} />}
        title={t("bank.settings.rowTitle", language)}
        description={bankSettingsDescription(settings.state, settings.status, language)}
        wrapDescription
        action={
          <Button
            variant="secondary"
            size="sm"
            aria-label={t("bank.settings.configureLabel", language)}
            onClick={() => setOpen(true)}
          >
            {t("bank.settings.configure", language)}
          </Button>
        }
      />
      {open ? (
        <BankNotificationsSheet
          settings={settings}
          language={language}
          onClose={() => {
            settings.forgetToken();
            setOpen(false);
          }}
        />
      ) : null}
    </>
  );
}
