-- T306 (docs/modules/project/fin-de-chantier.md FC3, FC4): what was noted before the closing arrives whole, and the papers of what goes on are kept.

-- hydra.noted_at: the hour the phone noted the fact, said by the server for the current save only (ChangeContext.notedAt). It covers the photo, the problem and the team, not only the entry.
create or replace function hydra_site_takes(p_project uuid, p_made timestamptz default null) returns void language plpgsql stable as $$
declare
  v_name text;
  v_made timestamptz := coalesce(p_made, nullif(current_setting('hydra.noted_at', true), '')::timestamptz);
begin
  select name into v_name from project where id = p_project and status = 'CLOTURE' and not coalesce(v_made < closed_at, false);
  if found then
    raise exception 'HYDRA:SITE_CLOSED:Le chantier « % » est clôturé : il ne reçoit plus de travaux, de commandes, de plans, de photos ni de personnes. L''argent encore dû se paie et s''encaisse. Le gérant peut le rouvrir depuis sa page.', v_name;
  end if;
end $$;

-- For the questions asked before a save (a problem, a voice): does this chantier take what is being saved?
create function hydra_site_runs(p_status text, p_closed_at timestamptz) returns boolean language sql stable as $$
  select p_status = 'ACTIF' or p_status = 'CLOTURE' and coalesce(nullif(current_setting('hydra.noted_at', true), '')::timestamptz < p_closed_at, false)
$$;
grant execute on function hydra_site_runs(text, timestamptz) to hydra_app;

-- Letters, deliveries of an order already given, statements signed by a subcontractor and invoices come after the work: their papers too.
create or replace function hydra_site_takes_paper(p_folder uuid) returns void language plpgsql stable as $$
begin
  perform hydra_site_takes(f.project_id) from doc_folder f
    where f.id = p_folder and coalesce(f.code, '') !~ '^(01|05|06)' and lower(f.name) <> 'finance';
end $$;
