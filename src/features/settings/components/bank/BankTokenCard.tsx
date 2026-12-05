"use client";

import { useState } from "react";
import { Copy, TriangleAlert } from "lucide-react";
import { Button } from "@/components/ui/Button";
import { Surface } from "@/components/ui/Surface";
import type { AppLanguage } from "@/domain/types";
import { t } from "@/shared/i18n";

// URL y token recién creado, cada uno con su botón de copiar. El token solo
// se ve aquí: es como una contraseña.
export function BankTokenCard({
  endpoint,
  token,
  language,
}: {
  endpoint: string;
  token: string;
  language: AppLanguage;
}) {
  const [copyMessage, setCopyMessage] = useState("");

  async function copy(value: string) {
    try {
      await navigator.clipboard.writeText(value);
      setCopyMessage(t("bank.settings.copied", language));
    } catch {
      setCopyMessage(t("bank.settings.copyFailed", language));
    }
  }

  return (
    <Surface as="section" variant="section" padding="sm" className="grid gap-3">
      <CopyField
        label={t("bank.settings.endpoint", language)}
        value={endpoint}
        copyLabel={t("bank.settings.copyEndpoint", language)}
        onCopy={() => void copy(endpoint)}
      />
      <CopyField
        label={t("bank.settings.token", language)}
        value={token}
        copyLabel={t("bank.settings.copyToken", language)}
        onCopy={() => void copy(token)}
      />
      <p className="flex gap-2 text-xs font-semibold leading-relaxed text-[var(--app-warning)]">
        <TriangleAlert size={16} aria-hidden="true" className="mt-0.5 shrink-0" />
        <span>{t("bank.settings.tokenWarning", language)}</span>
      </p>
      <p role="status" aria-live="polite" className="text-xs text-[var(--app-text-muted)]">
        {copyMessage}
      </p>
    </Surface>
  );
}

function CopyField({
  label,
  value,
  copyLabel,
  onCopy,
}: {
  label: string;
  value: string;
  copyLabel: string;
  onCopy: () => void;
}) {
  return (
    <div className="grid min-w-0 gap-1.5">
      <p className="text-xs font-semibold uppercase tracking-wide text-[var(--app-text-muted)]">
        {label}
      </p>
      <code className="block select-all break-all rounded-[var(--app-radius-sm)] bg-[var(--app-panel-soft-alpha)] p-2 font-mono text-xs text-[var(--app-text)]">
        {value}
      </code>
      <Button
        size="sm"
        variant="soft"
        className="justify-self-start"
        leadingIcon={<Copy size={16} aria-hidden="true" />}
        onClick={onCopy}
      >
        {copyLabel}
      </Button>
    </div>
  );
}
