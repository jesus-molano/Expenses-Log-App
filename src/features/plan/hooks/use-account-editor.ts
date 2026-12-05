"use client";

import { type FormEvent, useState } from "react";
import type { BalanceAccountRole, BankSource } from "@/domain/types";
import type { BalanceAccountInput } from "@/stores/app/account-commands";
import type { AccountSummary } from "../lib/account-summary";

// "none": sin notificaciones del banco.
export type AccountBankChoice = BankSource | "none";

type EditorState = {
  // null: cuenta nueva.
  accountId: string | null;
  name: string;
  role: BalanceAccountRole;
  bankSource: AccountBankChoice;
  cardLast4: string;
};

// Alta y edición de cuentas (nombre, papel, banco del que llegan sus
// notificaciones y tarjeta) y su borrado con confirmación.
export function useAccountEditor({
  summaries,
  onAdd,
  onUpdate,
  onDelete,
}: {
  summaries: AccountSummary[];
  onAdd: (input: BalanceAccountInput) => void;
  onUpdate: (accountId: string, input: BalanceAccountInput) => void;
  // Recibe la cuenta tal como estaba, para avisar de que se ha borrado.
  onDelete: (summary: AccountSummary) => void;
}) {
  const [editor, setEditor] = useState<EditorState | null>(null);
  const [confirmingDelete, setConfirmingDelete] = useState(false);
  const editing = editor?.accountId
    ? (summaries.find((summary) => summary.account.id === editor.accountId) ?? null)
    : null;

  // La primera cuenta suele ser la de los recibos; después, una del día a día.
  function openAdd() {
    const hasBills = summaries.some((summary) => summary.account.role === "bills");
    setEditor({
      accountId: null,
      name: "",
      role: hasBills ? "spending" : "bills",
      bankSource: "none",
      cardLast4: "",
    });
  }

  function openEdit(accountId: string) {
    const summary = summaries.find((item) => item.account.id === accountId);
    if (!summary) return;
    setEditor({
      accountId,
      name: summary.account.name,
      role: summary.account.role,
      bankSource: summary.account.bankSource ?? "none",
      cardLast4: summary.account.cardLast4 ?? "",
    });
  }

  function close() {
    setEditor(null);
    setConfirmingDelete(false);
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    if (!editor) return;
    // El campo de la tarjeta solo deja enviar 4 cifras o nada.
    const input: BalanceAccountInput = {
      name: editor.name,
      role: editor.role,
      bankSource: editor.bankSource === "none" ? null : editor.bankSource,
      cardLast4: editor.cardLast4.trim() || null,
    };
    if (editor.accountId) onUpdate(editor.accountId, input);
    else onAdd(input);
    close();
  }

  function confirmDelete() {
    if (editing) onDelete(editing);
    close();
  }

  return {
    open: editor !== null,
    isNew: editor !== null && editor.accountId === null,
    // La cuenta que se edita (null al crear una).
    editing,
    name: editor?.name ?? "",
    role: editor?.role ?? "bills",
    bankSource: editor?.bankSource ?? "none",
    cardLast4: editor?.cardLast4 ?? "",
    setName: (name: string) => setEditor((current) => (current ? { ...current, name } : current)),
    setRole: (role: BalanceAccountRole) =>
      setEditor((current) => (current ? { ...current, role } : current)),
    setBankSource: (bankSource: AccountBankChoice) =>
      setEditor((current) => (current ? { ...current, bankSource } : current)),
    // Solo cifras, como mucho 4.
    setCardLast4: (cardLast4: string) =>
      setEditor((current) =>
        current ? { ...current, cardLast4: cardLast4.replace(/\D/g, "").slice(0, 4) } : current,
      ),
    openAdd,
    openEdit,
    close,
    submit,
    confirmingDelete: confirmingDelete && editing !== null,
    requestDelete: () => setConfirmingDelete(true),
    cancelDelete: () => setConfirmingDelete(false),
    confirmDelete,
  };
}
