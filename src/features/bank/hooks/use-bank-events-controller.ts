"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import {
  fetchBankEvents,
  updateBankEventRemote,
  type BankEventChange,
} from "@/data/bank/bank-events-client";
import {
  clearBankEventsCache,
  readBankEventsCache,
  writeBankEventsCache,
} from "@/data/persistence/bank-events-cache";
import { readSyncMeta } from "@/data/persistence/sync-meta-store";
import type { BankEvent } from "@/domain/bank-events";
import type { BankEventStatus } from "@/domain/bank-notifications";
import type { ExpenseOccurrence, ExpenseStore } from "@/domain/types";
import { CLOUD_PULL_THROTTLE_MS } from "@/stores/app/sync-policy";
import type { SyncStatus } from "@/stores/app/store-types";
import { planBankEventApplication, type BankEventAction } from "../lib/apply-bank-events";

// "available": hay sesión y el servidor lee los movimientos; "signed-out":
// sin sesión; "unavailable": el servidor no tiene Supabase (modo local).
export type BankEventsAvailability = "unknown" | "available" | "signed-out" | "unavailable";

export type AutoPaidBankEvent = { event: BankEvent; occurrence: ExpenseOccurrence };

type Options = {
  store: ExpenseStore;
  syncStatus: SyncStatus;
  payOccurrence: (occurrence: ExpenseOccurrence, amountPaid: number) => void;
  togglePaid: (occurrence: ExpenseOccurrence) => void;
  // Un recibo pagado solo con su notificación, para avisar con "Deshacer".
  onAutoPaid?: (paid: AutoPaidBankEvent) => void;
  now?: () => Date;
};

// Movimientos del banco del usuario: los lee al abrir la app, al volver a
// ella (como mucho cada 30 s, igual que el store) y al pedirlo; los guarda en
// el dispositivo para verlos sin conexión, y aplica los nuevos cuando el
// store ya está sincronizado: un recibo que casa se paga con el importe real
// (una sola vez, también entre dispositivos) y el resto solo cuenta para el
// saldo. Sin sesión o en modo local no hay movimientos.
export function useBankEventsController({
  store,
  syncStatus,
  payOccurrence,
  togglePaid,
  onAutoPaid,
  now = () => new Date(),
}: Options) {
  const [events, setEvents] = useState<BankEvent[]>([]);
  const [availability, setAvailability] = useState<BankEventsAvailability>("unknown");
  const [refreshing, setRefreshing] = useState(false);
  const fetchingRef = useRef(false);
  const lastFetchRef = useRef(0);
  const availabilityRef = useRef<BankEventsAvailability>("unknown");
  const processingRef = useRef(new Set<string>());
  // Los comandos del store y el aviso cambian en cada render: se leen aquí.
  const latest = useRef({ payOccurrence, togglePaid, onAutoPaid, now });
  useEffect(() => {
    latest.current = { payOccurrence, togglePaid, onAutoPaid, now };
  });

  const replaceEvent = useCallback((changed: BankEvent) => {
    setEvents((current) => {
      const next = current.map((event) => (event.id === changed.id ? changed : event));
      writeBankEventsCache(readSyncMeta().ownerId, next);
      return next;
    });
  }, []);

  const refresh = useCallback(async ({ force = false }: { force?: boolean } = {}) => {
    if (fetchingRef.current || (typeof navigator !== "undefined" && navigator.onLine === false)) {
      return;
    }
    const elapsed = Date.now() - lastFetchRef.current;
    if (!force && (availabilityRef.current === "unavailable" || elapsed < CLOUD_PULL_THROTTLE_MS)) {
      return;
    }
    fetchingRef.current = true;
    lastFetchRef.current = Date.now();
    setRefreshing(true);
    try {
      const result = await fetchBankEvents();
      const nextAvailability = result.status === "ok" ? "available" : result.status;
      availabilityRef.current = nextAvailability;
      setAvailability(nextAvailability);
      if (result.status === "ok") {
        setEvents(result.events);
        writeBankEventsCache(readSyncMeta().ownerId, result.events);
      } else {
        setEvents([]);
        clearBankEventsCache();
      }
    } catch {
      // Sin red o con el servidor caído se quedan los de la caché.
    } finally {
      fetchingRef.current = false;
      setRefreshing(false);
    }
  }, []);

  // Al abrir: primero lo guardado en el dispositivo, después el servidor.
  useEffect(() => {
    const initial = window.setTimeout(() => {
      const cached = readBankEventsCache(readSyncMeta().ownerId);
      if (cached.length) setEvents(cached);
      void refresh({ force: true });
    }, 0);
    return () => window.clearTimeout(initial);
  }, [refresh]);

  // Al volver a la app o recuperar la red, y cuando el store termina de
  // sincronizar (el mismo momento en que trae la nube).
  useEffect(() => {
    const resume = () => {
      if (document.visibilityState === "visible") void refresh();
    };
    document.addEventListener("visibilitychange", resume);
    window.addEventListener("online", resume);
    return () => {
      document.removeEventListener("visibilitychange", resume);
      window.removeEventListener("online", resume);
    };
  }, [refresh]);

  useEffect(() => {
    if (syncStatus !== "synced") return;
    const timer = window.setTimeout(() => void refresh(), 0);
    return () => window.clearTimeout(timer);
  }, [refresh, syncStatus]);

  const runAction = useCallback(
    async (action: BankEventAction) => {
      const change: BankEventChange =
        action.type === "review"
          ? { status: "needs_review", fromStatuses: ["new"] }
          : { status: "applied", accountId: action.accountId, fromStatuses: ["new"] };
      const changed = await updateBankEventRemote(action.event.id, change);
      if (!changed) {
        // Otro dispositivo lo decidió antes: se trae lo que hizo.
        void refresh({ force: true });
        return;
      }
      if (action.type === "pay") {
        latest.current.payOccurrence(action.occurrence, action.event.amount);
        latest.current.onAutoPaid?.({ event: changed, occurrence: action.occurrence });
      }
      replaceEvent(changed);
    },
    [refresh, replaceEvent],
  );

  // Solo con el store sincronizado: antes, un recibo pagado en otro
  // dispositivo podría parecer pendiente aquí.
  useEffect(() => {
    if (syncStatus !== "synced" || availability !== "available") return;
    const actions = planBankEventApplication(events, store, latest.current.now()).filter(
      (action) => !processingRef.current.has(action.event.id),
    );
    if (!actions.length) return;
    actions.forEach((action) => processingRef.current.add(action.event.id));
    void (async () => {
      for (const action of actions) {
        try {
          await runAction(action);
        } catch {
          // Se reintenta con la siguiente lectura.
          processingRef.current.delete(action.event.id);
        }
      }
    })();
  }, [availability, events, runAction, store, syncStatus]);

  const changeEvent = useCallback(
    async (event: BankEvent, change: BankEventChange) => {
      const changed = await updateBankEventRemote(event.id, change);
      if (changed) replaceEvent(changed);
      else void refresh({ force: true });
      return changed;
    },
    [refresh, replaceEvent],
  );

  // Revisión a mano desde Cuentas. Cada acción devuelve el movimiento
  // cambiado, o null si otro dispositivo lo cambió antes.
  const assignEvent = useCallback(
    (event: BankEvent, accountId: string) =>
      changeEvent(event, { status: "applied", accountId }),
    [changeEvent],
  );
  const ignoreEvent = useCallback(
    (event: BankEvent) => changeEvent(event, { status: "ignored" }),
    [changeEvent],
  );
  const restoreEvent = useCallback(
    (event: BankEvent, status: BankEventStatus) =>
      changeEvent(event, { status, accountId: event.accountId }),
    [changeEvent],
  );
  const payBillWithEvent = useCallback(
    async (event: BankEvent, occurrence: ExpenseOccurrence, accountId: string | null) => {
      const changed = await changeEvent(event, {
        status: "applied",
        accountId: accountId ?? event.accountId,
      });
      if (changed) latest.current.payOccurrence(occurrence, event.amount);
      return changed;
    },
    [changeEvent],
  );
  // Deshace un recibo pagado con un movimiento: vuelve a pendiente y el
  // movimiento queda por revisar.
  const undoBillPayment = useCallback(
    async (event: BankEvent, occurrence: ExpenseOccurrence) => {
      latest.current.togglePaid({ ...occurrence, status: "paid" });
      return changeEvent(event, { status: "needs_review" });
    },
    [changeEvent],
  );

  return {
    events,
    availability,
    refreshing,
    refresh: useCallback(() => refresh({ force: true }), [refresh]),
    assignEvent,
    ignoreEvent,
    restoreEvent,
    payBillWithEvent,
    undoBillPayment,
  };
}

export type BankEventsController = ReturnType<typeof useBankEventsController>;
