-- Notificaciones del banco reenviadas por MacroDroid. Solo añade tablas: la
-- app y el cron funcionan antes y despues de aplicarla, y se puede volver a
-- ejecutar sin efecto.
--
-- - bank_ingest_tokens: un token personal por usuario para que MacroDroid
--   llame a POST /api/bank-notifications. Solo se guarda su SHA-256 en
--   hexadecimal; el token en claro se ensena una vez al crearlo. El usuario
--   lee y borra su fila; crearla o cambiarla solo lo hacen las rutas del
--   servidor con la service role.
-- - bank_events: lo leido de cada notificacion (importe, tipo, comercio,
--   ultimos 4 digitos, saldo si lo dice). Nunca el texto original: `summary`
--   es una descripcion hecha con los campos leidos. Los codigos y mensajes de
--   seguridad no llegan a guardarse. Se conservan 180 dias: la ruta de
--   entrada borra los mas antiguos del usuario al guardar uno nuevo.

create table if not exists public.bank_ingest_tokens (
  user_id uuid primary key references auth.users(id) on delete cascade,
  token_hash text not null unique,
  created_at timestamptz not null default now(),
  last_used_at timestamptz,
  alert_threshold numeric not null default 0,
  alerts_enabled boolean not null default true,
  constraint bank_ingest_tokens_hash_check check (token_hash ~ '^[0-9a-f]{64}$'),
  constraint bank_ingest_tokens_threshold_check check (
    alert_threshold >= 0 and alert_threshold <= 10000
  )
);

create table if not exists public.bank_events (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id) on delete cascade,
  dedupe_key text not null,
  bank text not null,
  kind text not null,
  direction text not null,
  amount numeric not null,
  merchant text,
  card_last4 text,
  reported_balance numeric,
  occurred_at timestamptz not null,
  status text not null default 'new',
  summary text,
  -- Cuenta del store a la que va el movimiento (null: sin asignar). La pone
  -- la ruta de entrada si la puede resolver, o la app al revisarlo.
  account_id text,
  created_at timestamptz not null default now(),
  constraint bank_events_bank_check check (bank in ('bbva', 'sabadell', 'other')),
  constraint bank_events_kind_check check (
    kind in (
      'purchase',
      'bizum_out',
      'bizum_in',
      'direct_debit',
      'transfer_out',
      'income',
      'unknown'
    )
  ),
  constraint bank_events_direction_check check (direction in ('out', 'in')),
  constraint bank_events_amount_check check (amount > 0),
  constraint bank_events_status_check check (
    status in ('new', 'needs_review', 'applied', 'ignored')
  ),
  constraint bank_events_merchant_check check (
    merchant is null or char_length(merchant) <= 60
  ),
  constraint bank_events_card_check check (
    card_last4 is null or card_last4 ~ '^[0-9]{4}$'
  ),
  constraint bank_events_summary_check check (
    summary is null or char_length(summary) <= 120
  ),
  constraint bank_events_account_check check (
    account_id is null or account_id ~ '^[A-Za-z0-9_-]{1,80}$'
  ),
  constraint bank_events_dedupe_check check (char_length(dedupe_key) <= 120),
  unique (user_id, dedupe_key)
);

create index if not exists bank_events_user_occurred_idx
  on public.bank_events (user_id, occurred_at desc);

alter table public.bank_ingest_tokens enable row level security;
alter table public.bank_events enable row level security;

drop policy if exists "bank ingest tokens select own" on public.bank_ingest_tokens;
drop policy if exists "bank ingest tokens delete own" on public.bank_ingest_tokens;
drop policy if exists "bank events select own" on public.bank_events;
drop policy if exists "bank events update own" on public.bank_events;
drop policy if exists "bank events delete own" on public.bank_events;

create policy "bank ingest tokens select own" on public.bank_ingest_tokens
  for select using ((select auth.uid()) = user_id);

create policy "bank ingest tokens delete own" on public.bank_ingest_tokens
  for delete using ((select auth.uid()) = user_id);

create policy "bank events select own" on public.bank_events
  for select using ((select auth.uid()) = user_id);

create policy "bank events update own" on public.bank_events
  for update using ((select auth.uid()) = user_id)
  with check ((select auth.uid()) = user_id);

create policy "bank events delete own" on public.bank_events
  for delete using ((select auth.uid()) = user_id);

-- El usuario solo ve los datos de su token (no el hash) y solo cambia el
-- estado y la cuenta de sus movimientos. Lo demas lo escribe la service role.
revoke all on table public.bank_ingest_tokens from anon, authenticated;
grant select (user_id, created_at, last_used_at, alert_threshold, alerts_enabled)
  on table public.bank_ingest_tokens to authenticated;
grant delete on table public.bank_ingest_tokens to authenticated;
grant select, insert, update, delete on table public.bank_ingest_tokens to service_role;

revoke all on table public.bank_events from anon, authenticated;
grant select, delete on table public.bank_events to authenticated;
grant update (status, account_id) on table public.bank_events to authenticated;
grant select, insert, update, delete on table public.bank_events to service_role;
