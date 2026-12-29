-- T306 (docs/modules/project/fin-de-chantier.md FC1 to FC6): a closed chantier takes no new work; the money still due goes on.

alter table project add column closed_at timestamptz;

-- When it was closed, whoever writes it. A chantier closed before this day has no date: it is closed for everything.
create function hydra_site_closed_at() returns trigger language plpgsql as $$
begin
  if new.status = 'CLOTURE' and (tg_op = 'INSERT' or old.status <> 'CLOTURE') then new.closed_at := now(); end if;
  if new.status <> 'CLOTURE' then new.closed_at := null; end if;
  return new;
end $$;
create trigger site_closed_at before insert or update of status on project for each row execute function hydra_site_closed_at();

-- The one sentence, for the application and for the rules below. p_made: the moment the fact was noted (a phone without network sends it later).
create function hydra_site_takes(p_project uuid, p_made timestamptz default null) returns void language plpgsql stable as $$
declare v_name text;
begin
  select name into v_name from project where id = p_project and status = 'CLOTURE' and not coalesce(p_made < closed_at, false);
  if found then
    raise exception 'HYDRA:SITE_CLOSED:Le chantier « % » est clôturé : il ne reçoit plus de travaux, de commandes, de documents ni de personnes. L''argent encore dû se paie et s''encaisse. Le gérant peut le rouvrir depuis sa page.', v_name;
  end if;
end $$;

-- After the insert: « on conflict do nothing » that writes nothing is not refused.
create function hydra_site_open() returns trigger language plpgsql as $$
begin
  if new.project_id is not null then perform hydra_site_takes(new.project_id); end if;
  return null;
end $$;

do $$
declare t text;
begin
  foreach t in array array['project_member', 'ouvrage', 'bordereau_version', 'project_article', 'purchase_order', 'site_request', 'item_need', 'price_request',
      'supplier_quote', 'material_approval', 'site_day', 'site_week_task', 'site_team', 'site_meeting', 'quality_test', 'site_test', 'extra_work', 'mkt_stop',
      'sub_contract', 'mkt_market', 'stock_exit', 'ticket', 'pce_plan', 'lin_line', 'lin_special'] loop
    execute format('create trigger site_open after insert on %I for each row execute function hydra_site_open()', t);
  end loop;
end $$;

create function hydra_site_open_entry() returns trigger language plpgsql as $$
begin
  perform hydra_site_takes(new.project_id, new.captured_at);
  return null;
end $$;
create trigger site_open after insert on site_entry for each row execute function hydra_site_open_entry();

-- An order written before the closing: it is not sent, nor approved, after.
create trigger site_open_sent after update of status on purchase_order for each row
  when (new.status in ('PENDING_APPROVAL', 'CONFIRMED') and old.status in ('DRAFT', 'PENDING_APPROVAL') and new.status <> old.status)
  execute function hydra_site_open();

-- « Finance » keeps taking papers: an invoice and the proof of a payment come after the work.
create function hydra_site_takes_paper(p_folder uuid) returns void language plpgsql stable as $$
begin
  perform hydra_site_takes(f.project_id) from doc_folder f where f.id = p_folder and coalesce(f.code, '') not like '06%' and lower(f.name) <> 'finance';
end $$;
create function hydra_site_open_paper() returns trigger language plpgsql as $$
begin
  if tg_table_name = 'document' then perform hydra_site_takes_paper(new.folder_id);
  else perform hydra_site_takes_paper(d.folder_id) from document d where d.id = new.document_id;
  end if;
  return null;
end $$;
create trigger site_open after insert on document for each row execute function hydra_site_open_paper();
create trigger site_open_moved after update of folder_id on document for each row when (new.folder_id <> old.folder_id) execute function hydra_site_open_paper();
create trigger site_open after insert on document_revision for each row execute function hydra_site_open_paper();
