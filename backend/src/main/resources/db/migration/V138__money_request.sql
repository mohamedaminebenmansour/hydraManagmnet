-- V138 — T130 (docs/modules/cash/demande-argent.md, D257): the team of the day and a request of money, said on the phone.
--   1. money_request: the holder of a box asks; somebody who may send money answers. It moves no money by itself:
--      « Envoyer » makes a transfer that follows the rules of any transfer.
--   2. site_day_phone: which sending of the phone wrote a sheet of the day (sent ten times = once).

create table money_request (
  id            uuid primary key,                          -- made by the phone or the page: sending ten times = one request
  org_id        uuid not null references organization(id),
  pot_id        uuid not null references cash_pot(id),
  project_id    uuid references project(id),               -- the chantier chosen on the phone
  amount        numeric(18,3) not null check (amount > 0),
  reason        text check (length(reason) <= 500),
  asked_by      uuid not null references app_user(id),
  captured_at   timestamptz not null default now(),
  created_at    timestamptz not null default now(),
  phone_id      uuid references mobile_phone(id),
  status        text not null default 'PENDING' check (status in ('PENDING', 'SENT', 'REFUSED')),
  decided_by    uuid references app_user(id),
  decided_at    timestamptz,
  refuse_reason text,
  movement_id   uuid references cash_movement(id),
  constraint chk_money_request_decided check ((status = 'PENDING') = (decided_at is null) and (decided_at is null) = (decided_by is null)),
  constraint chk_money_request_answer  check ((status = 'SENT') = (movement_id is not null) and (status = 'REFUSED') = (refuse_reason is not null))
);
create unique index uq_money_request_waiting on money_request (org_id, pot_id) where status = 'PENDING';
create index ix_money_request_author on money_request (org_id, asked_by, created_at desc);
create index ix_money_request_movement on money_request (movement_id) where movement_id is not null;
comment on table money_request is 'A holder of a cash box asks for money. One waiting request per box.';

create table site_day_phone (
  id                uuid primary key,                      -- made by the phone
  org_id            uuid not null references organization(id),
  day_id            uuid not null references site_day(id) on delete cascade,
  phone_id          uuid not null references mobile_phone(id),
  author_id         uuid not null references app_user(id),
  people            numeric(8,2) not null,
  captured_at       timestamptz not null,
  received_at       timestamptz not null default now(),
  clock_gap_seconds integer,
  lat               numeric(9,6) check (lat between -90 and 90),
  lng               numeric(9,6) check (lng between -180 and 180),
  accuracy_m        numeric(8,1) check (accuracy_m >= 0),
  position_mocked   boolean not null default false,
  constraint chk_site_day_phone_position check (num_nonnulls(lat, lng) in (0, 2))
);
create index ix_site_day_phone_day on site_day_phone (org_id, day_id);
create index ix_site_day_phone_author on site_day_phone (org_id, author_id, received_at desc);
create index ix_site_day_phone_phone on site_day_phone (phone_id);

do $$
declare t text;
begin
  foreach t in array array['money_request', 'site_day_phone'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
    perform hydra_enable_history(t);
  end loop;
end $$;
grant select, insert, update on money_request to hydra_app;
grant select, insert on site_day_phone to hydra_app;
