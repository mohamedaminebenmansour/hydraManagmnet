-- V240 — T385 (docs/modules/platform/trois-alertes.md): « Pas utile » on a warning of the chantier: it goes for this person while nothing changed, and the company counts it.
create table warning_word (
  id             uuid primary key default gen_random_uuid(),
  org_id         uuid not null references organization(id),
  project_id     uuid not null references project(id),
  person_id      uuid not null references app_user(id),
  kind           text not null check (kind in ('STOCK_LOW', 'FUEL_GAP', 'MACHINE_SILENT')),
  subject_id     uuid not null,
  mark           text not null check (length(mark) between 1 and 40),
  reason         text not null check (length(reason) <= 300),
  said_at        timestamptz not null default now(),
  taken_back_at  timestamptz
);
comment on table warning_word is 'T385: this warning was not useful to this person. subject_id: the article or the machine. mark: the fact it was made from (last entry of the store, month, last sheet): a new fact brings the warning back. reason: what was read.';
create unique index ux_warning_word on warning_word (person_id, kind, project_id, subject_id, mark) where taken_back_at is null;
create index ix_warning_word_count on warning_word (org_id, kind, said_at) where taken_back_at is null;
create index ix_warning_word_project on warning_word (project_id);

alter table warning_word enable row level security;
alter table warning_word force row level security;
create policy tenant_isolation on warning_word for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
select hydra_enable_history('warning_word');
grant select, insert, update on warning_word to hydra_app;

insert into module_part (module, kind, code) values ('STOCK', 'CONTROL', 'STOCK_LOW'), ('MACHINE', 'CONTROL', 'MACHINE_SILENT');
