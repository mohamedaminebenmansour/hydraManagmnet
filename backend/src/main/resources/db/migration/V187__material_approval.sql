-- V187 — T237 (docs/modules/purchase/agrements.md, D317): « Agréments ». The material shown to the client before it is ordered, and the client's answer.
-- A refused file stays as it is: another material for the same article is another line.
create table material_approval (
  id           uuid primary key,
  org_id       uuid not null references organization(id),
  project_id   uuid not null references project(id),
  item_id      uuid not null references stock_item(id),
  brand        text check (length(trim(brand)) between 1 and 120),       -- the maker, or the supplier who gives the paper
  reference    text check (length(trim(reference)) between 1 and 60),    -- the number of the file sent
  sent_on      date,                                                     -- null: still to send
  answer       text check (answer in ('ACCEPTED', 'NOTED', 'REFUSED')),  -- NOTED: accepted with remarks
  answered_on  date,
  note         text check (length(note) <= 500),
  version      integer not null default 0,
  created_by   uuid not null references app_user(id),
  updated_by   uuid references app_user(id),
  created_at   timestamptz not null default now(),
  updated_at   timestamptz,
  constraint ck_material_approval_answer check ((answer is null) = (answered_on is null) and (answer is null or sent_on is not null) and (answered_on is null or answered_on >= sent_on))
);
comment on table material_approval is 'One material shown to the client of a chantier, and the answer.';
create index ix_material_approval_project on material_approval (org_id, project_id, item_id);
create index ix_material_approval_item on material_approval (item_id);

alter table material_approval enable row level security;
alter table material_approval force row level security;
create policy tenant_isolation on material_approval for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, update, delete on material_approval to hydra_app;
select hydra_enable_history('material_approval', 'project_id');
