-- V153 — T164 (docs/modules/field/besoin.md, D278): « J'ai besoin de… », the request that climbs.
--   1. site_request: what the chantier asks. Money keeps its own request (money_request, V138);
--   2. site_request_act: how it ends: an exit, a transfer, an order, a day of a machine or of people, a word;
--   3. site_request_now: where it is. Read from the acts each time, so an exit taken back or an order cancelled opens it again by itself;
--   4. who sees it and who serves it;
--   5. the circuit of HYDRA for these requests. It stops at the first person who may decide (DM1).

-- 1. The request -------------------------------------------------------------------------------------------------------------
create table site_request (
  id             uuid primary key,
  org_id         uuid not null references organization(id),
  project_id     uuid not null references project(id),
  kind           text not null check (kind in ('MATERIAL', 'MACHINE', 'PEOPLE', 'OTHER')),
  what           text not null check (length(trim(what)) between 2 and 200),
  item_id        uuid references stock_item(id),
  resource_id    uuid references site_resource(id),
  quantity       numeric(18,3) check (quantity > 0),
  unit           text check (length(unit) <= 20),
  needed_on      date,
  urgent         boolean not null default false,
  article_id     uuid references project_article(id),
  party_id       uuid references party(id),
  note           text check (length(note) <= 500),
  status         text not null default 'PENDING' check (status in ('PENDING', 'ACCEPTED', 'REFUSED', 'CANCELLED')),
  serve          text check (serve in ('STORE', 'BUY', 'SITE')),
  serve_by       uuid references app_user(id),
  asked_by       uuid not null references app_user(id),
  captured_at    timestamptz not null,
  created_at     timestamptz not null default now(),
  accepted_at    timestamptz,
  ended_by       uuid references app_user(id),
  ended_at       timestamptz,
  end_reason     text check (length(end_reason) <= 500),
  explain_before timestamptz,
  explained_at   timestamptz,
  explanation    text check (length(explanation) <= 500),
  constraint ck_site_request_accepted check ((status = 'ACCEPTED') = (serve is not null)),
  constraint ck_site_request_refused check (status <> 'REFUSED' or length(trim(end_reason)) > 0)
);
comment on column site_request.party_id is 'The subcontractor for whom it is asked. Empty = our own work.';
comment on column site_request.serve is 'Who has it once accepted: the store, the buyer, or the people who run the chantier.';
comment on column site_request.explain_before is 'DM5: accepted at once because urgent; its reason is asked before this moment.';
create index ix_site_request_site on site_request (org_id, project_id, created_at desc);
create index ix_site_request_asker on site_request (org_id, asked_by, created_at desc);
create index ix_site_request_open on site_request (org_id, status) where status in ('PENDING', 'ACCEPTED');
create index ix_site_request_item on site_request (org_id, item_id) where item_id is not null;

create table site_request_photo (
  document_id  uuid primary key references document(id),
  request_id   uuid not null references site_request(id),
  org_id       uuid not null references organization(id)
);
create index ix_site_request_photo_request on site_request_photo (org_id, request_id);

-- 2. The acts ------------------------------------------------------------------------------------------------------------------
create table site_request_act (
  id          uuid primary key,
  org_id      uuid not null references organization(id),
  request_id  uuid not null references site_request(id),
  kind        text not null check (kind in ('EXIT', 'TRANSFER', 'ORDER', 'DAY', 'WORD')),
  quantity    numeric(18,3) check (quantity > 0),
  move_id     uuid references stock_move(id),
  order_id    uuid references purchase_order(id),
  day         date,
  words       text check (length(words) <= 500),
  created_by  uuid not null references app_user(id),
  created_at  timestamptz not null default now(),
  constraint ck_site_request_act_link check (case kind when 'EXIT' then move_id is not null when 'TRANSFER' then move_id is not null when 'ORDER' then order_id is not null
                                                       when 'DAY' then day is not null else length(trim(words)) > 0 end)
);
create index ix_site_request_act_request on site_request_act (org_id, request_id, created_at);
create index ix_site_request_act_order on site_request_act (org_id, order_id) where order_id is not null;
create index ix_site_request_act_day on site_request_act (org_id, day) where day is not null;

do $$
declare t text;
begin
  foreach t in array array['site_request', 'site_request_photo', 'site_request_act'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
  end loop;
end $$;
grant select, insert, update on site_request to hydra_app;
grant select, insert on site_request_photo to hydra_app;
grant select, insert on site_request_act to hydra_app;
select hydra_enable_history('site_request');
select hydra_enable_history('site_request_act', 'request_id');
select hydra_enable_history('site_request_photo', 'request_id');

-- 3. Where it is ---------------------------------------------------------------------------------------------------------------
-- waits_long: only a warning, for what still waits. Asked in free words, without an item: one act is its answer, because the units cannot be compared.
-- served: what was given, sent, or really ordered. A draft order serves nothing yet: the buyer still has it in hand.
create view site_request_now with (security_invoker = true) as
select r.*, a.served, a.draft_id,
       case when r.status = 'PENDING' then 'DECIDE'
            when r.status in ('REFUSED', 'CANCELLED') then r.status
            when a.said or (case when r.quantity is null or r.item_id is null then a.any_served else a.served >= r.quantity end) then 'DONE'
            else 'SERVE' end as state,
       case r.status when 'PENDING' then coalesce(r.needed_on < current_date, false) or r.created_at < now() - case when r.urgent then interval '4 hours' else interval '1 day' end
                     when 'ACCEPTED' then r.urgent or coalesce(r.needed_on <= current_date, false) or r.accepted_at < now() - interval '2 days' else false end as waits_long
  from site_request r
  cross join lateral (
    select coalesce(sum(x.quantity) filter (where x.live and x.kind in ('EXIT', 'TRANSFER', 'ORDER')), 0) as served,
           coalesce(bool_or(x.live and x.kind in ('EXIT', 'TRANSFER', 'ORDER')), false) as any_served,
           coalesce(bool_or(x.kind in ('DAY', 'WORD')), false) as said,
           (array_agg(x.order_id order by x.created_at desc) filter (where x.draft))[1] as draft_id
      from (select t.*, case t.kind when 'ORDER' then o.status::text in ('PENDING_APPROVAL', 'CONFIRMED', 'CLOSED')
                                    else not exists (select 1 from stock_move b where b.reverses_id = t.move_id) end as live,
                   coalesce(t.kind = 'ORDER' and o.status::text = 'DRAFT', false) as draft
              from site_request_act t left join purchase_order o on o.id = t.order_id where t.request_id = r.id) x) a;
grant select on site_request_now to hydra_app;

-- 4. Rights --------------------------------------------------------------------------------------------------------------------
-- Who serves it: the store and the buyer by their right. On the chantier, the person who decided keeps it while he is there; others who check the chantier may help.
create function hydra_serves_request(p_project uuid, p_serve text, p_by uuid, p_user uuid) returns boolean language sql stable as $$
  select exists (select 1 from app_user u where u.id = p_user and u.is_owner)
      or (p_serve = 'SITE' and p_by = p_user)
      or exists (select 1 from (values (case p_serve when 'STORE' then 'STOCK_MOVE' when 'BUY' then 'PURCHASE_WRITE' else 'FIELD_CHECK' end)) as n(perm)
                  where hydra_has_permission(p_user, n.perm) and hydra_sees_project(p_project, p_user, n.perm))
$$;

-- Whose turn it is: the storekeeper for the store, the buyer for the order, the person who decided for the chantier. When there is none, or he is away or gone,
-- everybody who may; when nobody may, the gérant. So a request always has an owner, and a chantier with a storekeeper does not ask six people at the same time.
create function hydra_request_turn(p_project uuid, p_serve text, p_by uuid, p_user uuid) returns boolean language sql stable as $$
  with able as (
    select u.id, u.is_owner, case p_serve when 'STORE' then hydra_holds_role(p_project, u.id, 'MAGASIN') when 'BUY' then hydra_holds_role(p_project, u.id, 'ACHAT') else u.id = p_by end as first
      from project p join app_user u on u.org_id = p.org_id and u.is_active and (u.absent_until is null or u.absent_until < current_date)
     where p.id = p_project and (p_serve = 'SITE' and u.id = p_by or not u.is_owner and hydra_serves_request(p.id, p_serve, p_by, u.id)))
  select case when exists (select 1 from able where first) then exists (select 1 from able where first and id = p_user)
              when exists (select 1 from able) then exists (select 1 from able where id = p_user)
              else exists (select 1 from app_user u where u.id = p_user and u.is_owner) end
$$;

-- Who reads it: who asked, who decides or decided, and who serves this chantier. A person from outside sees only what he asked (DP-23).
create function hydra_sees_request(p_request uuid, p_user uuid) returns boolean language sql stable as $$
  select exists (select 1 from site_request r join app_user u on u.id = p_user and u.org_id = r.org_id
                  where r.id = p_request and (r.asked_by = u.id or u.is_owner
                        or hydra_serves_request(r.project_id, 'STORE', null, u.id) or hydra_serves_request(r.project_id, 'BUY', null, u.id)
                        or hydra_serves_request(r.project_id, 'SITE', r.serve_by, u.id)
                        or exists (select 1 from process_instance i join process_step_instance s on s.instance_id = i.id
                                    where i.org_id = r.org_id and i.subject_type = 'SITE_REQUEST' and i.subject_id = r.id and s.status <> 'SKIPPED'
                                      and (s.assignee_user_id = u.id or s.completed_by = u.id or hydra_holds_role(r.project_id, u.id, s.assignee_role)))))
$$;

-- 5. The circuit of HYDRA --------------------------------------------------------------------------------------------------------
-- Nothing leaves and nothing is paid by a yes here: the order that may follow has its own visa.
with t as (
  insert into process_template (key, name, org_id, active, subject_type, conditions, priority, way)
  values ('SITE_REQUEST_APPROVAL', 'Demande du chantier', null, true, 'SITE_REQUEST', '{}'::jsonb, 1000, 'HYBRID') returning id)
insert into process_template_step (template_id, step_order, step_key, name, assignee_role, due_days, decide_upto)
select t.id, s.n, 'VISA_' || s.role, s.name, s.role, 1, s.upto
  from t cross join (values (1, 'CHEF_CHANTIER', 'Accord du chef de chantier', 1000::numeric), (2, 'CHEF_PROJET', 'Accord du chef de projet', 10000),
                            (3, 'OWNER', 'Accord du gérant', null)) as s(n, role, name, upto);
