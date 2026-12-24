-- V137 — T129 (docs/modules/terrain-mobile.md §0, SV2 to SV8, D256): what the site app sends.
--   1. site_entry: the phone, the files it will send after the entry, and the kind PAPER;
--   2. site_media: a photo or a voice;
--   3. site_problem: when, where and from which phone a problem was said (the problem itself stays a ticket);
--   4. mobile_setting: voice, Wi-Fi, reminder.

-- 1. The entry ----------------------------------------------------------------------------------------------------------
alter table site_entry drop constraint site_entry_kind_check;
alter table site_entry add constraint site_entry_kind_check check (kind in ('RECEPTION', 'WORK', 'CASH', 'PAPER'));
alter table site_entry add column phone_id uuid references mobile_phone(id);
alter table site_entry add column files_expected int not null default 0 check (files_expected between 0 and 10);
alter table site_entry add column paper_kind text check (paper_kind in ('INVOICE', 'DELIVERY', 'OTHER'));
alter table site_entry add constraint chk_site_entry_paper check ((kind = 'PAPER') = (paper_kind is not null));
create index ix_site_entry_phone on site_entry (org_id, phone_id) where phone_id is not null;
comment on column site_entry.files_expected is 'The entry arrives first; its photos and its voice follow one by one.';
comment on column site_entry.paper_kind is 'A photographed paper to file. It never makes an invoice or a payment by itself.';

-- The function of V76: a paper needs only FIELD_CHECK, like a quantity.
create or replace function hydra_can_check_entry(p_project uuid, p_kind text, p_user uuid) returns boolean
  language sql stable as $$
  select exists (select 1 from app_user u where u.id = p_user and u.is_owner)
      or (hydra_sees_project(p_project, p_user, 'FIELD_CHECK')
          and (select count(distinct rp.permission_id) from user_role ur join role_permission rp on rp.role_id = ur.role_id
                where ur.user_id = p_user
                  and rp.permission_id in ('FIELD_CHECK', case p_kind when 'RECEPTION' then 'STOCK_MOVE'
                                                                     when 'CASH' then 'CASH_SUBMIT' else 'FIELD_CHECK' end))
              = case when p_kind in ('WORK', 'PAPER') then 1 else 2 end
          and (p_kind <> 'RECEPTION'
               or exists (select 1 from project_member pm where pm.project_id = p_project and pm.user_id = p_user)))
$$;

-- 2. Files --------------------------------------------------------------------------------------------------------------
alter table site_media add column kind text not null default 'PHOTO' check (kind in ('PHOTO', 'VOICE'));
alter table ticket_attachment drop constraint ticket_attachment_phase_check;
alter table ticket_attachment add constraint ticket_attachment_phase_check
  check (phase in ('BEFORE', 'AFTER', 'OTHER', 'DELIVERABLE', 'VOICE'));

-- 3. A problem said on the phone ----------------------------------------------------------------------------------------
create table site_problem (
  id                uuid primary key,                      -- made by the phone: sending ten times = one ticket
  org_id            uuid not null references organization(id),
  ticket_id         uuid not null references ticket(id) on delete cascade,
  phone_id          uuid not null references mobile_phone(id),
  author_id         uuid not null references app_user(id),
  captured_at       timestamptz not null,
  received_at       timestamptz not null default now(),
  clock_gap_seconds integer,
  lat               numeric(9,6) check (lat between -90 and 90),
  lng               numeric(9,6) check (lng between -180 and 180),
  accuracy_m        numeric(8,1) check (accuracy_m >= 0),
  position_at       timestamptz,
  position_mocked   boolean not null default false,
  files_expected    int not null default 0 check (files_expected between 0 and 10),
  constraint chk_site_problem_position check (num_nonnulls(lat, lng) in (0, 2))
);
create index ix_site_problem_author on site_problem (org_id, author_id, received_at desc);
create index ix_site_problem_ticket on site_problem (ticket_id);
create index ix_site_problem_phone on site_problem (phone_id);

create table site_problem_media (
  id            uuid primary key,                          -- made by the phone
  org_id        uuid not null references organization(id),
  problem_id    uuid not null references site_problem(id) on delete cascade,
  document_id   uuid not null references document(id),
  sha256        text not null,
  created_at    timestamptz not null default now()
);
create index ix_site_problem_media_problem on site_problem_media (org_id, problem_id);
create index ix_site_problem_media_document on site_problem_media (document_id);

-- 4. Settings of the app ------------------------------------------------------------------------------------------------
alter table mobile_setting add column voice_seconds int not null default 60 check (voice_seconds between 15 and 180);
alter table mobile_setting add column photos_on_wifi boolean not null default false;
alter table mobile_setting add column reminder_hour int default 18 check (reminder_hour between 6 and 22);
comment on column mobile_setting.reminder_hour is 'Hour of the reminder « some entries have not left ». Null: no reminder.';

do $$
declare t text;
begin
  foreach t in array array['site_problem', 'site_problem_media'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
    perform hydra_enable_history(t);
  end loop;
end $$;
grant select, insert on site_problem, site_problem_media to hydra_app;
