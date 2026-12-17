-- V67 — Money V1.2 (docs/modules/tresorerie.md, 15 §7.1, 39 R4 / R16, D140): the bank is the truth.
--   1. bank_import_profile: the columns of a bank's file, saved per bank account (1 click after the first import);
--   2. bank_statement: one imported file (sha256 only, the file itself is never stored), opening / closing balance;
--   3. bank_line: one line of the bank, unique key per account (overlapping statements never double a line),
--      linked to at most one movement and a movement to at most one line;
--   4. permission BANK_RECONCILE (OWNER, DIRECTION, FINANCE).
-- Every table: org_id, row-level security, history.

-- 1. Column profile per bank account ---------------------------------------------------------------------------------
create table if not exists bank_import_profile (
  id              uuid primary key default gen_random_uuid(),
  org_id          uuid not null references organization(id),
  pot_id          uuid not null references cash_pot(id),
  header_row      int not null default 0 check (header_row >= 0),
  col_date        int not null check (col_date >= 0),
  col_value_date  int check (col_value_date >= 0),
  col_label       int not null check (col_label >= 0),
  col_debit       int check (col_debit >= 0),
  col_credit      int check (col_credit >= 0),
  col_amount      int check (col_amount >= 0),
  col_balance     int check (col_balance >= 0),
  updated_by      uuid references app_user(id),
  updated_at      timestamptz not null default now(),
  -- Either one signed amount column, or debit and credit columns.
  check (col_amount is not null or (col_debit is not null and col_credit is not null))
);
create unique index if not exists uq_bank_import_profile_pot on bank_import_profile (org_id, pot_id);

-- 2. Imported statements -----------------------------------------------------------------------------------------
create table if not exists bank_statement (
  id               uuid primary key default gen_random_uuid(),
  org_id           uuid not null references organization(id),
  pot_id           uuid not null references cash_pot(id),
  file_name        text not null,
  file_sha256      text not null check (file_sha256 ~ '^[0-9a-f]{64}$'),
  first_date       date,
  last_date        date,
  opening_balance  numeric(18,3),
  closing_balance  numeric(18,3),
  lines_read       int not null default 0,
  lines_new        int not null default 0,
  lines_skipped    int not null default 0,
  forced_reason    text,
  imported_by      uuid not null references app_user(id),
  imported_at      timestamptz not null default now()
);
create unique index if not exists uq_bank_statement_file on bank_statement (org_id, pot_id, file_sha256);
create index if not exists idx_bank_statement_pot on bank_statement (org_id, pot_id, last_date desc);

-- 3. Bank lines ---------------------------------------------------------------------------------------------------
create table if not exists bank_line (
  id            uuid primary key default gen_random_uuid(),
  org_id        uuid not null references organization(id),
  pot_id        uuid not null references cash_pot(id),
  statement_id  uuid not null references bank_statement(id),
  line_no       int not null,
  op_date       date not null,
  value_date    date,
  label         text not null default '',
  amount        numeric(18,3) not null check (amount <> 0),        -- + money in, − money out
  balance       numeric(18,3),
  line_key      text not null,
  status        text not null default 'UNMATCHED' check (status in ('UNMATCHED', 'MATCHED', 'EXPLAINED')),
  movement_id   uuid references cash_movement(id),
  matched_auto  boolean not null default false,
  matched_by    uuid references app_user(id),
  matched_at    timestamptz,
  explain_note  text,
  created_at    timestamptz not null default now(),
  check ((status = 'MATCHED') = (movement_id is not null))
);
create unique index if not exists uq_bank_line_key on bank_line (org_id, pot_id, line_key);
create unique index if not exists uq_bank_line_movement on bank_line (movement_id) where movement_id is not null;
create index if not exists idx_bank_line_status on bank_line (org_id, pot_id, status, op_date);
create index if not exists idx_bank_line_statement on bank_line (statement_id);

do $$
declare t text;
begin
  foreach t in array array['bank_import_profile', 'bank_statement', 'bank_line'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('drop policy if exists tenant_isolation on %I', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org()))'
                   ' with check (org_id = (select hydra_current_org()))', t);
    perform hydra_enable_history(t);
  end loop;
end $$;

-- 4. Permission -------------------------------------------------------------------------------------------------
insert into permission (id, description) values
 ('BANK_RECONCILE', 'Importer les relevés bancaires et rapprocher les lignes')
on conflict (id) do nothing;

insert into role_permission (role_id, permission_id)
select r.id, 'BANK_RECONCILE' from role r where r.org_id is null and r.code in ('OWNER', 'DIRECTION', 'FINANCE')
on conflict (role_id, permission_id) do nothing;
