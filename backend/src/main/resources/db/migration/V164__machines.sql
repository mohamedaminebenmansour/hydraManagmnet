-- T171 (docs/modules/field/engins.md EN1 to EN9, D290): breakdowns, the mechanic, and the papers that name a machine.

create table machine_breakdown (
  id             uuid primary key,
  org_id         uuid not null references organization(id),
  resource_id    uuid not null references site_resource(id),
  project_id     uuid not null references project(id),
  started_on     date not null,
  what           text not null check (length(trim(what)) between 3 and 300),
  document_id    uuid references document(id),
  reported_by    uuid not null references app_user(id),
  reported_at    timestamptz not null default now(),
  missing        text check (length(missing) <= 300),
  missing_by     uuid references app_user(id),
  missing_at     timestamptz,
  repaired_on    date,
  repair         text check (length(trim(repair)) between 3 and 300),
  repaired_by    uuid references app_user(id),
  repaired_at    timestamptz,
  constraint chk_machine_breakdown_done check (num_nonnulls(repaired_on, repair, repaired_by, repaired_at) in (0, 4) and (repaired_on is null or repaired_on >= started_on))
);
comment on table machine_breakdown is 'A machine stopped: where, since when, what is wrong, what is missing, and the repair. Never deleted.';
create unique index uq_machine_breakdown_open on machine_breakdown (org_id, resource_id) where repaired_on is null;
create index ix_machine_breakdown_machine on machine_breakdown (org_id, resource_id, started_on desc);
create index ix_machine_breakdown_project on machine_breakdown (project_id);
create index ix_machine_breakdown_document on machine_breakdown (document_id) where document_id is not null;

create table machine_paper (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  resource_id  uuid not null references site_resource(id),
  facture_id   uuid references facture(id) on delete cascade,
  movement_id  uuid references cash_movement(id) on delete cascade,
  what         text not null check (what in ('RENT', 'REPAIR', 'FUEL', 'OTHER')),
  hours        numeric(18,2) check (hours > 0 and hours <= 100000),
  from_day     date,
  to_day       date,
  amount       numeric(18,3) check (amount > 0),
  created_by   uuid not null references app_user(id),
  created_at   timestamptz not null default now(),
  constraint chk_machine_paper_one check (num_nonnulls(facture_id, movement_id) = 1),
  constraint chk_machine_paper_hours check (hours is null and from_day is null and to_day is null or hours is not null and from_day <= to_day and to_day - from_day <= 366)
);
comment on column machine_paper.amount is 'The part of this machine, before tax. Empty = the paper is for this machine only.';
create unique index uq_machine_paper_facture on machine_paper (facture_id, resource_id) where facture_id is not null;
create unique index uq_machine_paper_movement on machine_paper (movement_id, resource_id) where movement_id is not null;
create index ix_machine_paper_machine on machine_paper (org_id, resource_id);

do $$
declare t text;
begin
  foreach t in array array['machine_breakdown', 'machine_paper'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
  end loop;
end $$;
grant select, insert, update on machine_breakdown to hydra_app;
grant select, insert, delete on machine_paper to hydra_app;
select hydra_enable_history('machine_breakdown', 'resource_id');
select hydra_enable_history('machine_paper', 'resource_id');

insert into permission (id, description) values
 ('MACHINE_READ',   'Voir les engins de ses chantiers et dire qu''un engin est en panne'),
 ('MACHINE_REPAIR', 'Dire ce qui manque pour réparer un engin, et qu''il est réparé')
on conflict (id) do nothing;
insert into role (org_id, code, label, scope_type)
select null::uuid, 'MECHANIC', 'Mécanicien', 'ALL' where not exists (select 1 from role where org_id is null and code = 'MECHANIC');
insert into role_permission (role_id, permission_id)
select r.id, p.id from role r cross join (values ('PROJECT_READ'), ('FIELD_CREATE'), ('PAPER_SEND'), ('TICKET_READ'), ('TICKET_WRITE'), ('MACHINE_READ'), ('MACHINE_REPAIR')) as p(id)
 where r.org_id is null and r.code = 'MECHANIC'
on conflict (role_id, permission_id) do nothing;
insert into role_permission (role_id, permission_id)
select distinct role_id, 'MACHINE_READ' from role_permission where permission_id = 'SITE_DAY_READ'
on conflict (role_id, permission_id) do nothing;
insert into role_permission (role_id, permission_id)
select r.id, 'MACHINE_REPAIR' from role r where r.org_id is null and r.code in ('OWNER', 'CONDUCTEUR', 'CHEF_CHANTIER')
on conflict (role_id, permission_id) do nothing;
