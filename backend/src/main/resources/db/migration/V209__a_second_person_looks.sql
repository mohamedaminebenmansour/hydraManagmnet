-- T350 (D361): six rules where a second person looks. docs/modules/cash/README.md, docs/modules/saisies-terrain.md R13, docs/modules/purchase/README.md.

-- 1. A payment made from a bank line waits for another person. The mark belongs to the payment, so it follows it on every line it is matched with, until that person says « vu ».
-- A table of its own: a validated payment does not change (hydra_cash_guard).
create table bank_check (
  movement_id uuid primary key references cash_movement(id) on delete cascade,
  org_id      uuid not null references organization(id),
  made_by     uuid not null references app_user(id),
  created_at  timestamptz not null default now(),
  seen_by     uuid references app_user(id),
  seen_at     timestamptz,
  check ((seen_by is null) = (seen_at is null))
);
create index ix_bank_check_org on bank_check (org_id) where seen_at is null;
create index ix_bank_check_made on bank_check (made_by);
create index ix_bank_check_seen on bank_check (seen_by) where seen_by is not null;
insert into bank_check (movement_id, org_id, made_by, created_at)
select l.movement_id, l.org_id, l.matched_by, coalesce(l.matched_at, now()) from bank_line l
 where l.review_needed and l.reviewed_at is null and l.movement_id is not null and l.matched_by is not null on conflict do nothing;
alter table bank_check enable row level security;
alter table bank_check force row level security;
create policy tenant_isolation on bank_check using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, update on bank_check to hydra_app;
select hydra_enable_history('bank_check', 'movement_id');

-- The payments of a bank line that nobody else has looked at yet.
create function hydra_line_checks(p_line uuid) returns setof bank_check language sql stable as $$
  select c.* from bank_check c where c.seen_at is null
     and (c.movement_id = (select l.movement_id from bank_line l where l.id = p_line) or c.movement_id in (select x.movement_id from bank_line_part x where x.bank_line_id = p_line))
$$;

-- 2. What a person sends from the site is accepted by another person. The company chooses (control SITE_SELF); the gérant always may, and it is written.
create function hydra_may_check_own(p_org uuid, p_user uuid) returns boolean language sql stable as $$
  select exists (select 1 from app_user u where u.id = p_user and u.org_id = p_org and u.is_owner)
      or exists (select 1 from control_rule c where c.org_id = p_org and c.code = 'SITE_SELF' and c.mode <> 'BLOCK')
$$;

-- The person who checks the work of this chantier (T315), for what this author sent: himself only if he may.
create function hydra_work_turn(p_project uuid, p_author uuid) returns uuid language sql stable as $$
  select u.id
    from project p join app_user u on u.org_id = p.org_id and u.is_active and (u.absent_until is null or u.absent_until < current_date)
    left join project_role_named n on n.project_id = p.id and n.role_code = 'WORK_CHECK'
    left join project_member m on m.project_id = p.id and m.user_id = u.id
   where p.id = p_project and hydra_can_check_entry(p.id, 'WORK', u.id) and (u.id is distinct from p_author or hydra_may_check_own(p.org_id, u.id))
   order by case when u.id = n.user_id then 0 when u.id = n.substitute_user_id then 1 when u.is_owner then 9
                 when hydra_holds_role(p.id, u.id, 'CONDUCTEUR') then 2 when hydra_holds_role(p.id, u.id, 'METREUR') then 3
                 when hydra_holds_role(p.id, u.id, 'CHEF_PROJET') then 4 else 5 end,
            m.user_id is null, m.created_at, u.created_at, u.id
   limit 1
$$;
comment on function hydra_work_turn(uuid, uuid) is 'The one person who checks the work sent by this author on this chantier (T315, T350).';

create or replace function hydra_work_turn(p_project uuid) returns uuid language sql stable as $$ select hydra_work_turn(p_project, null) $$;

-- 3. Small missing amounts of a cash count are accepted without a decision, up to a total of 30 days for one box or one person. Above, somebody decides.
alter table company_profile add column cash_small_gap_total numeric(18,3) not null default 10 check (cash_small_gap_total >= 0);
comment on column company_profile.cash_small_gap_total is 'Total of 30 days, for one box or one person, of the missing amounts accepted without a decision. Above, the gap waits for a decision.';
-- Who accepted bigger gaps keeps working as before: never less than five times the gap the company accepts.
update company_profile set cash_small_gap_total = greatest(10, cash_gap_tolerance * 5);
create index ix_cash_gap_small on cash_gap (org_id, created_at) where automatic and amount < 0;
