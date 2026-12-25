-- V167, T187 (docs/modules/platform/vitesse.md): what the database needs to read a large company as fast as a small one. No amount changes.

-- The state of a request reads its acts, and the index began with the company, which that question does not say: every act was read for every request.
create index ix_site_request_act_of on site_request_act (request_id);

-- Two rules of « Où va l'argent » that the database could not weigh: it expected ten payments, found thousands, and compared them one by one.
create statistics st_cash_movement_kind on (coalesce(money_kind, 'REAL')) from cash_movement;
create statistics st_cash_movement_origin on (coalesce(reverses_id, id)) from cash_movement;
analyze cash_movement;

-- Whose turn it is, said once for a chantier (every person at the same time) instead of once per person and per line. Same rule as V153 and V166: the old
-- question now reads the new answer, so there is one rule.
create function hydra_request_turns(p_project uuid, p_serve text, p_by uuid) returns setof uuid language sql stable as $$
  with able as materialized (
    select u.id, coalesce(case p_serve when 'STORE' then hydra_holds_role(p_project, u.id, 'MAGASIN') when 'BUY' then hydra_holds_role(p_project, u.id, 'ACHAT') else u.id = p_by end, false) as first
      from project p join app_user u on u.org_id = p.org_id and u.is_active and (u.absent_until is null or u.absent_until < current_date)
     where p.id = p_project and (p_serve = 'SITE' and u.id = p_by or not u.is_owner and hydra_serves_request(p.id, p_serve, p_by, u.id)))
  select id from able where first or not exists (select 1 from able a where a.first)
  union all
  select u.id from project p join app_user u on u.org_id = p.org_id and u.is_owner where p.id = p_project and not exists (select 1 from able)
$$;
comment on function hydra_request_turns(uuid, text, uuid) is 'T164, T187: who serves the accepted requests of this chantier. Ask once per chantier, never once per request.';

create or replace function hydra_request_turn(p_project uuid, p_serve text, p_by uuid, p_user uuid) returns boolean language sql stable as $$
  select exists (select 1 from hydra_request_turns(p_project, p_serve, p_by) t where t = p_user)
$$;

create function hydra_message_turns(p_project uuid, p_held uuid) returns setof uuid language sql stable as $$
  with able as materialized (
    select u.id, case when u.id = p_held then 0
                      when u.id = (select s.listener_id from voice_setting s where s.org_id = p.org_id and s.project_id = p.id) then 1
                      when u.id = (select s.listener_id from voice_setting s where s.org_id = p.org_id and s.project_id is null) then 2
                      else 3 end as rank, u.is_owner
      from project p join app_user u on u.org_id = p.org_id and u.is_active and (u.absent_until is null or u.absent_until < current_date)
     where p.id = p_project and hydra_listens(p.id, u.id)),
  first as (select min(rank) as rank from able where rank < 3 or not is_owner)
  select a.id from able a, first f where a.rank = f.rank and (a.rank < 3 or not a.is_owner)
  union all
  select u.id from project p join app_user u on u.org_id = p.org_id and u.is_owner, first f where p.id = p_project and f.rank is null
$$;
comment on function hydra_message_turns(uuid, uuid) is 'T176, T187: who listens to the messages of this chantier. Ask once per chantier, never once per message.';

create or replace function hydra_message_turn(p_project uuid, p_held uuid, p_user uuid) returns boolean language sql stable as $$
  select exists (select 1 from hydra_message_turns(p_project, p_held) t where t = p_user)
$$;

-- The questions « may this person see it, whose turn is it » are asked for each line. Written in SQL, PostgreSQL plans them again at every call; in PL/pgSQL it
-- keeps the plan: 3 to 5 times faster. The text of each rule does not change by one letter: it is only put in another envelope.
-- « cost 1000 » tells the planner that it is a real question (0,1 ms), so it never asks it 22 times for one line.
do $do$
declare f record;
begin
  for f in select p.proname, p.prosrc, pg_get_function_arguments(p.oid) as args from pg_proc p join pg_language l on l.oid = p.prolang
            where p.pronamespace = 'public'::regnamespace and l.lanname = 'sql' and p.proconfig is null and p.proname in (
              'hydra_can_check_entry', 'hydra_has_permission', 'hydra_holds_role', 'hydra_keeps_money', 'hydra_listens', 'hydra_message_turn', 'hydra_request_turn', 'hydra_sees_message',
              'hydra_sees_money', 'hydra_sees_pot', 'hydra_sees_process', 'hydra_sees_project', 'hydra_sees_project_any', 'hydra_sees_request', 'hydra_serves_request') loop
    execute format('create or replace function %I(%s) returns boolean language plpgsql stable cost 1000 as %L', f.proname, f.args, 'begin return (' || rtrim(f.prosrc, E' \n;') || '); end');
  end loop;
end $do$;
