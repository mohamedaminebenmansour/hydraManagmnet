-- T391 (docs/modules/field/arrivee.md AR8 to AR12): « Il manque », « Abîmé ». The word of the site becomes a problem, given to a named person.
-- ticket_told: beside the one who has the ticket, the people it was told to. They see it in « À faire » and may solve it.
create table ticket_told (
  ticket_id  uuid not null references ticket(id) on delete cascade,
  user_id    uuid not null references app_user(id),
  org_id     uuid not null references organization(id),
  created_at timestamptz not null default now(),
  primary key (ticket_id, user_id)
);
comment on table ticket_told is 'T391: who was told of a signalement beside its responsible person.';
create index ix_ticket_told_user on ticket_told (user_id);
create index ix_ticket_told_org on ticket_told (org_id);
alter table ticket_told enable row level security;
alter table ticket_told force row level security;
create policy tenant_isolation on ticket_told for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, delete on ticket_told to hydra_app;
select hydra_enable_history('ticket_told', 'ticket_id');

-- The problem of a truck. One for each entry: sent twice = one.
create table delivery_problem (
  entry_id   uuid primary key references site_entry(id),
  ticket_id  uuid not null unique references ticket(id) on delete cascade,
  org_id     uuid not null references organization(id),
  created_at timestamptz not null default now()
);
comment on table delivery_problem is 'T391: the signalement made from « il manque » or « abîmé ». The entry stays what the site said; the answer is in the signalement.';
create index ix_delivery_problem_org on delivery_problem (org_id);
alter table delivery_problem enable row level security;
alter table delivery_problem force row level security;
create policy tenant_isolation on delivery_problem for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert on delivery_problem to hydra_app;
select hydra_enable_history('delivery_problem', 'ticket_id');

-- Who answers. No line: the values below, for everybody.
create table delivery_setting (
  org_id     uuid primary key references organization(id),
  answers    text not null default 'ORDERER' check (answers in ('ORDERER', 'STORE')),
  tell_other boolean not null default true,
  updated_by uuid references app_user(id),
  updated_at timestamptz not null default now()
);
comment on column delivery_setting.answers is 'Who has the problem first: ORDERER, the person who ordered; STORE, the storekeeper of the chantier.';
comment on column delivery_setting.tell_other is 'The other one of the two is told too, and may answer.';
create index ix_delivery_setting_updated_by on delivery_setting (updated_by);
alter table delivery_setting enable row level security;
alter table delivery_setting force row level security;
create policy tenant_isolation on delivery_setting for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, update on delivery_setting to hydra_app;
select hydra_enable_history('delivery_setting');

-- Who orders must be able to read the problem and to answer: the ready role « Achats » had no right on the signalements at all.
insert into role_permission (role_id, permission_id)
select r.id, p.id from role r join permission p on p.id in ('TICKET_READ', 'TICKET_WRITE') where r.org_id is null and r.code = 'ACHAT' on conflict do nothing;
