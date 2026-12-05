import type { SupabaseClient } from "@supabase/supabase-js";

export type Json =
  | string
  | number
  | boolean
  | null
  | { [key: string]: Json | undefined }
  | Json[];

export type UUID = `${string}-${string}-${string}-${string}-${string}`;

export type Database = {
  public: {
    Tables: {
      app_stores: {
        Row: {
          user_id: UUID;
          store: Json;
          // Solo existe con la migración 20261023120000 aplicada.
          revision?: number;
          created_at: string;
          updated_at: string;
        };
        Insert: {
          user_id: UUID;
          store: Json;
          created_at?: string;
          updated_at?: string;
        };
        Update: {
          user_id?: UUID;
          store?: Json;
          created_at?: string;
          updated_at?: string;
        };
        Relationships: [];
      };
      profiles: {
        Row: {
          id: UUID;
          email: string | null;
          currency: string;
          timezone: string;
          created_at: string;
          updated_at: string;
        };
        Insert: {
          id: UUID;
          email?: string | null;
          currency?: string;
          timezone?: string;
          created_at?: string;
          updated_at?: string;
        };
        Update: {
          id?: UUID;
          email?: string | null;
          currency?: string;
          timezone?: string;
          created_at?: string;
          updated_at?: string;
        };
        Relationships: [];
      };
      push_subscriptions: {
        // failure_count, last_failure_at y last_success_at llegan con la
        // migración 20261023220000_push_subscription_health: hasta aplicarla
        // no existen, por eso son opcionales también en Row.
        Row: {
          id: UUID;
          user_id: UUID;
          endpoint: string;
          p256dh: string;
          auth: string;
          created_at: string;
          updated_at: string;
          failure_count?: number;
          last_failure_at?: string | null;
          last_success_at?: string | null;
        };
        Insert: {
          id?: UUID;
          user_id: UUID;
          endpoint: string;
          p256dh: string;
          auth: string;
          created_at?: string;
          updated_at?: string;
          failure_count?: number;
          last_failure_at?: string | null;
          last_success_at?: string | null;
        };
        Update: {
          id?: UUID;
          user_id?: UUID;
          endpoint?: string;
          p256dh?: string;
          auth?: string;
          created_at?: string;
          updated_at?: string;
          failure_count?: number;
          last_failure_at?: string | null;
          last_success_at?: string | null;
        };
        Relationships: [];
      };
      push_reminder_deliveries: {
        Row: {
          id: UUID;
          user_id: UUID;
          reminder_key: string;
          kind: string;
          status: string;
          claimed_at: string | null;
          claim_token: UUID | null;
          delivered_at: string | null;
          created_at: string;
        };
        Insert: {
          id?: UUID;
          user_id: UUID;
          reminder_key: string;
          kind: string;
          status?: string;
          claimed_at?: string | null;
          claim_token?: UUID | null;
          delivered_at?: string | null;
          created_at?: string;
        };
        Update: {
          id?: UUID;
          user_id?: UUID;
          reminder_key?: string;
          kind?: string;
          status?: string;
          claimed_at?: string | null;
          claim_token?: UUID | null;
          delivered_at?: string | null;
          created_at?: string;
        };
        Relationships: [];
      };
      // Migracion 20261205120000_bank_notifications.
      bank_ingest_tokens: {
        Row: {
          user_id: UUID;
          token_hash: string;
          created_at: string;
          last_used_at: string | null;
          alert_threshold: number;
          alerts_enabled: boolean;
        };
        Insert: {
          user_id: UUID;
          token_hash: string;
          created_at?: string;
          last_used_at?: string | null;
          alert_threshold?: number;
          alerts_enabled?: boolean;
        };
        Update: {
          user_id?: UUID;
          token_hash?: string;
          created_at?: string;
          last_used_at?: string | null;
          alert_threshold?: number;
          alerts_enabled?: boolean;
        };
        Relationships: [];
      };
      bank_events: {
        Row: {
          id: UUID;
          user_id: UUID;
          dedupe_key: string;
          bank: string;
          kind: string;
          direction: string;
          amount: number;
          merchant: string | null;
          card_last4: string | null;
          reported_balance: number | null;
          occurred_at: string;
          status: string;
          summary: string | null;
          account_id: string | null;
          created_at: string;
        };
        Insert: {
          id?: UUID;
          user_id: UUID;
          dedupe_key: string;
          bank: string;
          kind: string;
          direction: string;
          amount: number;
          merchant?: string | null;
          card_last4?: string | null;
          reported_balance?: number | null;
          occurred_at: string;
          status?: string;
          summary?: string | null;
          account_id?: string | null;
          created_at?: string;
        };
        Update: {
          id?: UUID;
          user_id?: UUID;
          dedupe_key?: string;
          bank?: string;
          kind?: string;
          direction?: string;
          amount?: number;
          merchant?: string | null;
          card_last4?: string | null;
          reported_balance?: number | null;
          occurred_at?: string;
          status?: string;
          summary?: string | null;
          account_id?: string | null;
          created_at?: string;
        };
        Relationships: [];
      };
    };
    Views: Record<string, never>;
    Functions: {
      claim_push_reminder_delivery: {
        Args: {
          p_user_id: UUID;
          p_reminder_key: string;
          p_kind: string;
          p_lease_seconds?: number;
        };
        Returns: UUID | null;
      };
      save_app_store: {
        Args: {
          p_store: Json;
          p_expected_revision: number | null;
        };
        Returns: Json;
      };
      claim_push_subscription: {
        Args: {
          p_endpoint: string;
          p_p256dh: string;
          p_auth: string;
        };
        Returns: UUID;
      };
    };
    Enums: Record<string, never>;
    CompositeTypes: Record<string, never>;
  };
};

export type AppSupabaseClient = SupabaseClient<Database>;

export function toDatabaseUuid(value: string): UUID {
  if (
    !/^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(
      value,
    )
  ) {
    throw new Error("Invalid Supabase UUID.");
  }

  return value as UUID;
}
