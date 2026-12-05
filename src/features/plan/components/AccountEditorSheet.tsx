"use client";

import { type FormEvent, useState } from "react";
import { Trash2 } from "lucide-react";
import { Button } from "@/components/ui/Button";
import { ChoiceGroup } from "@/components/ui/ChoiceGroup";
import { Field } from "@/components/ui/Field";
import { SelectMenu } from "@/components/ui/SelectMenu";
import { Sheet } from "@/components/ui/Sheet";
import { ACCOUNT_NAME_MAX_LENGTH } from "@/domain/balance-accounts";
import type { AppLanguage, BalanceAccountRole } from "@/domain/types";
import { bankSourceOptions } from "@/features/bank/lib/bank-event-labels";
import { formatMessage, t } from "@/shared/i18n";
import type { AccountBankChoice } from "../hooks/use-account-editor";
import { accountRoleOptions, defaultAccountName } from "../lib/account-labels";
import { PlanSheetHeader } from "./PlanSheetHeader";

// Crear o editar una cuenta: nombre, para qué se usa y, opcionalmente, de
// qué banco llegan sus notificaciones y los 4 últimos dígitos de su tarjeta.
// Al editar, también se puede borrar (con confirmación aparte).
export function AccountEditorSheet({
  language,
  isNew,
  accountName,
  name,
  role,
  bankSource,
  cardLast4,
  onNameChange,
  onRoleChange,
  onBankSourceChange,
  onCardLast4Change,
  onClose,
  onSubmit,
  onDelete,
}: {
  language: AppLanguage;
  isNew: boolean;
  // Nombre visible de la cuenta que se edita.
  accountName?: string;
  name: string;
  role: BalanceAccountRole;
  bankSource: AccountBankChoice;
  cardLast4: string;
  onNameChange: (name: string) => void;
  onRoleChange: (role: BalanceAccountRole) => void;
  onBankSourceChange: (bankSource: AccountBankChoice) => void;
  onCardLast4Change: (cardLast4: string) => void;
  onClose: () => void;
  onSubmit: (event: FormEvent<HTMLFormElement>) => void;
  onDelete: () => void;
}) {
  const title = t(isNew ? "insights.accounts.newTitle" : "insights.accounts.editTitle", language);
  const fallbackName = defaultAccountName(role, language);
  const [bankMenuOpen, setBankMenuOpen] = useState(false);
  const bankOptions = bankSourceOptions(language);
  const bankLabel = bankOptions.find((option) => option.value === bankSource)?.label ?? "";
  const cardInvalid = cardLast4 !== "" && !/^\d{4}$/.test(cardLast4);

  return (
    <Sheet
      ariaLabelledBy="account-editor-title"
      onBackdropClick={onClose}
      contentClassName="sm:max-w-sm"
    >
      <form onSubmit={onSubmit} className="p-5">
        <PlanSheetHeader
          title={title}
          titleId="account-editor-title"
          subtitle={accountName}
          capitalizeSubtitle={false}
          onClose={onClose}
          language={language}
        />
        <div className="mt-5 grid gap-4">
          <Field
            label={t("insights.accounts.name", language)}
            hint={formatMessage("insights.accounts.nameHint", { name: fallbackName }, language)}
          >
            <input
              value={name}
              maxLength={ACCOUNT_NAME_MAX_LENGTH}
              autoComplete="off"
              placeholder={t("insights.accounts.namePlaceholder", language)}
              onChange={(event) => onNameChange(event.target.value)}
              className="input-control"
            />
          </Field>
          <ChoiceGroup
            label={t("insights.accounts.role", language)}
            value={role}
            options={accountRoleOptions(language)}
            onChange={onRoleChange}
            columns={1}
          />
          <div className="grid gap-1.5">
            <SelectMenu
              open={bankMenuOpen}
              onOpenChange={setBankMenuOpen}
              value={bankSource}
              label={`${t("bank.editor.bankSource", language)}: ${bankLabel}`}
              options={bankOptions}
              onChange={onBankSourceChange}
              align="left"
              keepOrder
            />
            <p className="text-xs font-medium text-[var(--app-text-subtle)]">
              {t("bank.editor.bankSourceHint", language)}
            </p>
          </div>
          <Field
            label={t("bank.editor.cardLast4", language)}
            hint={t("bank.editor.cardLast4Hint", language)}
            error={cardInvalid ? t("bank.editor.cardLast4Invalid", language) : undefined}
          >
            <input
              value={cardLast4}
              inputMode="numeric"
              autoComplete="off"
              maxLength={4}
              pattern="\d{4}"
              placeholder="1234"
              title={t("bank.editor.cardLast4Invalid", language)}
              aria-invalid={cardInvalid || undefined}
              onChange={(event) => onCardLast4Change(event.target.value)}
              className="input-control"
            />
          </Field>
        </div>
        <Button type="submit" variant="primary" className="mt-5 w-full">
          {t(isNew ? "insights.accounts.add" : "insights.accounts.save", language)}
        </Button>
        {isNew ? null : (
          <Button
            type="button"
            variant="ghost"
            className="mt-2 w-full text-[var(--app-danger)]"
            leadingIcon={<Trash2 size={16} aria-hidden="true" />}
            onClick={onDelete}
          >
            {t("insights.accounts.delete", language)}
          </Button>
        )}
      </form>
    </Sheet>
  );
}
