-- V254 — T455 (docs/modules/platform/import-excel.md IX10 to IX16): which records an import created, so that one button takes it back while nobody used them.
create table list_import (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization(id),
  kind        text not null check (kind in ('PARTIES', 'ITEMS', 'SUBS', 'STOCK', 'CASH')),
  file_name   text check (length(file_name) <= 200),
  created_by  uuid not null references app_user(id),
  created_at  timestamptz not null default now(),
  undone_by   uuid references app_user(id),
  undone_at   timestamptz,
  constraint ck_list_import_undone check ((undone_at is null) = (undone_by is null))
);
comment on table list_import is 'T455: one list brought from Excel. The file itself is not kept (IX1). undone_at: taken back.';
create index ix_list_import_org on list_import (org_id, kind, created_at desc);
create index ix_list_import_created_by on list_import (created_by);
create index ix_list_import_undone_by on list_import (undone_by);
alter table list_import enable row level security;
alter table list_import force row level security;
create policy tenant_isolation on list_import for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, update on list_import to hydra_app;
select hydra_enable_history('list_import');

create table list_import_line (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization(id),
  import_id   uuid not null references list_import(id),
  line        int not null check (line > 0),
  record_kind text not null check (record_kind in ('PARTY', 'ITEM', 'CONTRACT', 'MOVE', 'POT')),
  record_id   uuid not null,
  name        text not null
);
comment on table list_import_line is 'T455: what one line of the file created. record_id is not a foreign key: a third party taken back is deleted, and this line still says its name. POT: the starting balance of this account.';
create index ix_list_import_line_import on list_import_line (import_id);
create index ix_list_import_line_org on list_import_line (org_id);
alter table list_import_line enable row level security;
alter table list_import_line force row level security;
create policy tenant_isolation on list_import_line for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert on list_import_line to hydra_app;
