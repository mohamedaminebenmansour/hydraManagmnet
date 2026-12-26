-- T212 (VI-10): the wall between companies says which company, so the database plans for this company and not for the average one.
-- Written « org_id = (select hydra_current_org()) », the value is unknown when the question is planned: with one large company and forty small ones,
-- PostgreSQL expected 2 chantiers instead of 20, and the home page went from 3 to 168 seconds. Written « org_id = hydra_current_org() », it reads the value
-- to plan. The rule is the same: same tables, same commands, same company, and the value is still read again at each question, never kept in the plan.
do $$
declare
  p record;
  hidden constant text := '( SELECT hydra_current_org() AS hydra_current_org)';
begin
  for p in
    select c.oid::regclass as tbl, l.polname, pg_get_expr(l.polqual, l.polrelid) as q, pg_get_expr(l.polwithcheck, l.polrelid) as w
      from pg_policy l join pg_class c on c.oid = l.polrelid join pg_namespace n on n.oid = c.relnamespace
     where n.nspname = 'public'
  loop
    if coalesce(position(hidden in p.q), 0) + coalesce(position(hidden in p.w), 0) = 0 then continue; end if;
    execute format('alter policy %I on %s', p.polname, p.tbl)
      || coalesce(' using (' || replace(p.q, hidden, 'hydra_current_org()') || ')', '')
      || coalesce(' with check (' || replace(p.w, hidden, 'hydra_current_org()') || ')', '');
  end loop;
end $$;
