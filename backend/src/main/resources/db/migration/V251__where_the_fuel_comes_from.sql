-- V251 — T444 (docs/modules/stock/gasoil-du-depot.md GD1 to GD7): the litres of a day sheet come from our store or from a station. From the store, the storekeeper confirms the exit.

alter table site_day add column fuel_from text check (fuel_from in ('STORE', 'STATION'));
comment on column site_day.fuel_from is 'T444: where the litres of this sheet were taken. Null: nobody said it (sheets of before, or a sender who does not ask).';

create table fuel_exit (
  id             uuid primary key,
  org_id         uuid not null references organization(id),
  project_id     uuid not null references project(id),
  day_id         uuid not null references site_day(id),
  party_id       uuid references party(id),
  litres         numeric(12,3) not null check (litres > 0),
  stock_move_id  uuid references stock_move(id),
  reason         text check (length(reason) between 3 and 300),
  created_by     uuid not null references app_user(id),
  created_at     timestamptz not null default now(),
  constraint ck_fuel_exit_answer check ((stock_move_id is null) = (reason is not null))
);
comment on table fuel_exit is 'T444: the litres of a sheet that the storekeeper answered for: with the exit of the store, or with the reason why nothing left it. party_id: put in the machine of this subcontractor.';
create unique index uq_fuel_exit_move on fuel_exit (stock_move_id) where stock_move_id is not null;
create index ix_fuel_exit_day on fuel_exit (org_id, day_id);
create index ix_fuel_exit_project on fuel_exit (project_id);
create index ix_fuel_exit_party on fuel_exit (party_id);
create index ix_fuel_exit_created_by on fuel_exit (created_by);
alter table fuel_exit enable row level security;
alter table fuel_exit force row level security;
create policy tenant_isolation on fuel_exit for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert on fuel_exit to hydra_app;
select hydra_enable_history('fuel_exit', 'day_id');

create table fuel_paper (
  document_id    uuid primary key references document(id),
  org_id         uuid not null references organization(id),
  day_id         uuid not null references site_day(id),
  created_by     uuid not null references app_user(id),
  created_at     timestamptz not null default now()
);
comment on table fuel_paper is 'T444: the ticket of the station of a day sheet. A proof only: the money of the ticket is an expense of the cash box, written there.';
create index ix_fuel_paper_day on fuel_paper (org_id, day_id);
create index ix_fuel_paper_created_by on fuel_paper (created_by);
alter table fuel_paper enable row level security;
alter table fuel_paper force row level security;
create policy tenant_isolation on fuel_paper for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert on fuel_paper to hydra_app;
select hydra_enable_history('fuel_paper', 'day_id');

-- The litres said « from our store » that nobody answered for yet: one line per sheet, and one more per subcontractor whose own machine was filled.
-- A machine of ours that is lent stays in our line: its litres reach his account by sub_lent (V159), once.
-- An exit taken back (a reversed move) opens the question again.
create view fuel_to_give with (security_invoker = true) as
select d.org_id, d.id as day_id, d.project_id, d.day, d.created_by, c.party_id, sum(l.fuel_litres) - coalesce(min(g.litres), 0) as litres,
       string_agg(distinct r.name, ', ') as machines, string_agg(distinct t.name, ', ') as lent_to
  from site_day d
  join site_day_line l on l.day_id = d.id and l.fuel_litres > 0
  join site_resource r on r.id = l.resource_id
  left join sub_contract c on c.id = l.contract_id
  left join sub_contract o on o.id = l.lent_contract_id
  left join party t on t.id = o.party_id
  left join lateral (select sum(x.litres) as litres from fuel_exit x where x.day_id = d.id and x.party_id is not distinct from c.party_id
                        and not exists (select 1 from stock_move v where v.reverses_id = x.stock_move_id)) g on true
 where d.fuel_from = 'STORE'
 group by d.org_id, d.id, c.party_id
having sum(l.fuel_litres) > coalesce(min(g.litres), 0);
grant select on fuel_to_give to hydra_app;
