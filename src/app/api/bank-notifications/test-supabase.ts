import { vi } from "vitest";
import type { AppSupabaseClient } from "@/data/supabase/database.types";

// Supabase falso en memoria para los tests de las rutas del banco: guarda
// cada consulta encadenada (tabla, operación, filtros) y la resuelve contra
// unas tablas en memoria.

export type FakeQuery = {
  table: string;
  op: "select" | "insert" | "upsert" | "update" | "delete";
  columns?: string;
  head?: boolean;
  values?: Record<string, unknown>;
  options?: Record<string, unknown>;
  eq: Record<string, unknown>;
  gte: Record<string, unknown>;
  lt: Record<string, unknown>;
  in: Record<string, unknown[]>;
  limit?: number;
  single?: boolean;
  returning?: boolean;
};

type Row = Record<string, unknown>;

export type FakeTables = {
  bank_ingest_tokens: Row[];
  bank_events: Row[];
  app_stores: Row[];
  push_subscriptions: Row[];
  push_reminder_deliveries: Row[];
};

export function fakeSupabase(
  tables: Partial<FakeTables> = {},
  { failOn }: { failOn?: (query: FakeQuery) => boolean } = {},
) {
  const db: FakeTables = {
    bank_ingest_tokens: [],
    bank_events: [],
    app_stores: [],
    push_subscriptions: [],
    push_reminder_deliveries: [],
    ...tables,
  };
  const queries: FakeQuery[] = [];
  let sequence = 1;

  function matches(row: Row, query: FakeQuery) {
    return (
      Object.entries(query.eq).every(([key, value]) => row[key] === value) &&
      Object.entries(query.gte).every(([key, value]) => String(row[key]) >= String(value)) &&
      Object.entries(query.lt).every(([key, value]) => String(row[key]) < String(value)) &&
      Object.entries(query.in).every(([key, values]) => values.includes(row[key]))
    );
  }

  function project(row: Row, columns = "*") {
    if (columns === "*") return { ...row };
    return Object.fromEntries(
      columns.split(",").map((column) => column.trim()).map((column) => [column, row[column]]),
    );
  }

  function resolve(query: FakeQuery) {
    queries.push(query);
    if (failOn?.(query)) return { data: null, error: { code: "XX000", message: "boom" } };
    const rows = db[query.table as keyof FakeTables];

    switch (query.op) {
      case "select": {
        const found = rows.filter((row) => matches(row, query));
        if (query.head) return { data: null, count: found.length, error: null };
        const sorted = [...found].sort((a, b) =>
          String(b.occurred_at ?? "").localeCompare(String(a.occurred_at ?? "")),
        );
        const limited = sorted.slice(0, query.limit ?? sorted.length).map((row) => project(row, query.columns));
        return { data: query.single ? (limited[0] ?? null) : limited, error: null };
      }
      case "upsert":
      case "insert": {
        const values = query.values ?? {};
        const conflict = String(query.options?.onConflict ?? "")
          .split(",")
          .filter(Boolean);
        const existing = conflict.length
          ? rows.find((row) => conflict.every((key) => row[key] === values[key]))
          : undefined;
        if (existing) {
          if (query.options?.ignoreDuplicates) return { data: [], error: null };
          Object.assign(existing, values);
          return { data: query.single ? project(existing, query.columns) : [project(existing, query.columns)], error: null };
        }
        const row: Row = {
          id: `00000000-0000-4000-8000-${String(sequence++).padStart(12, "0")}`,
          created_at: new Date().toISOString(),
          alert_threshold: 0,
          alerts_enabled: true,
          last_used_at: null,
          status: "new",
          ...values,
        };
        rows.push(row);
        return { data: query.single ? project(row, query.columns) : [project(row, query.columns)], error: null };
      }
      case "update": {
        const changed = rows.filter((row) => matches(row, query));
        changed.forEach((row) => Object.assign(row, query.values));
        const data = changed.map((row) => project(row, query.columns));
        return { data: query.single ? (data[0] ?? null) : data, error: null };
      }
      case "delete": {
        const kept = rows.filter((row) => !matches(row, query));
        rows.splice(0, rows.length, ...kept);
        return { data: null, error: null };
      }
    }
  }

  function builder(table: string) {
    const query: Partial<FakeQuery> & { eq: Row; gte: Row; lt: Row; in: Record<string, unknown[]> } = {
      table,
      eq: {},
      gte: {},
      lt: {},
      in: {},
    };
    const chain = {
      select(columns = "*", options?: { head?: boolean }) {
        if (!query.op) query.op = "select";
        else query.returning = true;
        query.columns = columns;
        query.head = Boolean(options?.head);
        return chain;
      },
      insert(values: Row) {
        Object.assign(query, { op: "insert", values });
        return chain;
      },
      upsert(values: Row, options?: Row) {
        Object.assign(query, { op: "upsert", values, options });
        return chain;
      },
      update(values: Row) {
        Object.assign(query, { op: "update", values });
        return chain;
      },
      delete() {
        query.op = "delete";
        return chain;
      },
      eq(column: string, value: unknown) {
        query.eq[column] = value;
        return chain;
      },
      gte(column: string, value: unknown) {
        query.gte[column] = value;
        return chain;
      },
      lt(column: string, value: unknown) {
        query.lt[column] = value;
        return chain;
      },
      in(column: string, values: unknown[]) {
        query.in[column] = values;
        return chain;
      },
      order() {
        return chain;
      },
      limit(count: number) {
        query.limit = count;
        return chain;
      },
      maybeSingle() {
        query.single = true;
        return chain;
      },
      single() {
        query.single = true;
        return chain;
      },
      then<T>(onFulfilled: (value: ReturnType<typeof resolve>) => T, onRejected?: (error: unknown) => T) {
        return Promise.resolve(resolve(query as FakeQuery)).then(onFulfilled, onRejected);
      },
    };
    return chain;
  }

  const claims = new Set<string>();
  const rpc = vi.fn(async (_name: string, args: Record<string, string>) => {
    const key = `${args.p_user_id}|${args.p_kind}|${args.p_reminder_key}`;
    if (claims.has(key)) return { data: null, error: null };
    claims.add(key);
    return { data: "00000000-0000-4000-8000-00000000c1a1", error: null };
  });

  const client = { from: vi.fn((table: string) => builder(table)), rpc } as unknown as AppSupabaseClient;
  return { client, db, queries, rpc };
}
