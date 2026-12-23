-- V129 — T117 (docs/modules/stock/sortie.md, D245): an exit says for which article, who received it, and for a loss the cause and a photo.
--   stock_move stays the ledger and never changes. stock_exit is the paper around its lines (« bon de sortie »), as append-only as the ledger.

-- 1. What takes a move back -----------------------------------------------------------------------------------------------
-- Until now only the note said it (« REVERSE de <id> — … »), so a move could be taken back twice and a cancelled exit was still counted.
alter table stock_move add column reverses_id uuid references stock_move(id);
alter table stock_move disable trigger user;
update stock_move m set reverses_id = x.original
  from (select distinct on (o.id) r.id, o.id as original from stock_move r join stock_move o on o.org_id = r.org_id and o.id::text = substring(r.note from '^REVERSE de ([0-9a-f-]{36}) — ')
         order by o.id, r.created_at) x where x.id = m.id;
alter table stock_move enable trigger user;
create unique index uq_stock_move_reverses on stock_move (reverses_id) where reverses_id is not null;
comment on column stock_move.reverses_id is 'The move this one takes back. A move is taken back once.';

-- 2. The causes of a loss, a list of the company --------------------------------------------------------------------------
alter table company_list_item drop constraint company_list_item_list_check;
alter table company_list_item add constraint company_list_item_list_check check (list in ('TEST', 'CLAUSE', 'LOSS_CAUSE'));

-- 3. The exit -------------------------------------------------------------------------------------------------------------
create table stock_exit (
  id          uuid primary key,
  org_id      uuid not null references organization(id),
  project_id  uuid not null references project(id),
  location_id uuid not null references stock_location(id),
  kind        text not null check (kind in ('WORK', 'LOSS')),
  exit_date   date not null,
  article_id  uuid references project_article(id),
  receiver    text check (length(trim(receiver)) between 2 and 80),
  cause_id    uuid references company_list_item(id),
  note        text check (length(note) <= 500),
  created_by  uuid not null references app_user(id),
  created_at  timestamptz not null default now(),
  constraint chk_stock_exit_loss check ((kind = 'LOSS') = (cause_id is not null))
);
create index ix_stock_exit_org on stock_exit (org_id, exit_date desc);
create index ix_stock_exit_project on stock_exit (org_id, project_id, article_id);
create index ix_stock_exit_location on stock_exit (location_id);
create index ix_stock_exit_cause on stock_exit (cause_id) where cause_id is not null;
comment on column stock_exit.article_id is 'Article of the bordereau. Empty = the whole chantier, said by the person.';
comment on column stock_exit.receiver is 'Who took it away, in words. Empty when it was a subcontractor (stock_move.party_id) or a loss.';

create table stock_exit_line (
  move_id uuid primary key references stock_move(id),
  exit_id uuid not null references stock_exit(id),
  org_id  uuid not null references organization(id)
);
create index ix_stock_exit_line on stock_exit_line (org_id, exit_id);
create index ix_stock_exit_line_exit on stock_exit_line (exit_id);

create table stock_exit_photo (
  document_id uuid primary key references document(id),
  exit_id     uuid not null references stock_exit(id),
  org_id      uuid not null references organization(id)
);
create index ix_stock_exit_photo on stock_exit_photo (org_id, exit_id);
create index ix_stock_exit_photo_exit on stock_exit_photo (exit_id);

do $$
declare t text;
begin
  foreach t in array array['stock_exit', 'stock_exit_line', 'stock_exit_photo'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
    execute format('grant select, insert on %I to hydra_app', t);
    execute format('revoke update, delete on %I from hydra_app', t);
  end loop;
end $$;
select hydra_enable_history('stock_exit');
select hydra_enable_history('stock_exit_line', 'exit_id');
select hydra_enable_history('stock_exit_photo', 'exit_id');
