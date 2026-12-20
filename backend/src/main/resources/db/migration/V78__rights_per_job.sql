-- T16 / S0 (D151): one right per job. Target table: docs/core/ACCESS-MATRIX.md §3.
--   1. new permissions: purchase orders, invoices, bank accounts (STOCK_* now means stock only);
--   2. default roles get exactly what their job needs;
--   3. roles created by a company keep what they could do, and the change is written in the activity report;
--   4. SQL rules: who sees a money movement, a cash box, an approval;
--   5. folders: more readers for 01, 03, 05, 07, and a first matrix for 08 (SST);
--   6. everybody signs in again.

-- 1. Permissions ---------------------------------------------------------------------------------------------------------
insert into permission (id, description) values
 ('PURCHASE_READ',  'Voir les bons de commande et leurs prix'),
 ('PURCHASE_WRITE', 'Créer, valider et clôturer les bons de commande'),
 ('INVOICE_READ',   'Voir les factures fournisseurs'),
 ('INVOICE_WRITE',  'Saisir et valider les factures fournisseurs'),
 ('BANK_READ',      'Voir les comptes bancaires et la caisse centrale')
on conflict (id) do nothing;

-- 2. Default roles -------------------------------------------------------------------------------------------------------
insert into role_permission (role_id, permission_id)
select r.id, g.perm
  from (values
    ('OWNER','PURCHASE_READ'), ('OWNER','PURCHASE_WRITE'), ('OWNER','INVOICE_READ'), ('OWNER','INVOICE_WRITE'), ('OWNER','BANK_READ'),
    ('DIRECTION','PURCHASE_READ'), ('DIRECTION','INVOICE_READ'), ('DIRECTION','BANK_READ'), ('DIRECTION','CASH_READ'),
    ('FINANCE','PURCHASE_READ'), ('FINANCE','INVOICE_READ'), ('FINANCE','INVOICE_WRITE'), ('FINANCE','BANK_READ'),
    ('COMPTABLE_EXT','PURCHASE_READ'), ('COMPTABLE_EXT','INVOICE_READ'), ('COMPTABLE_EXT','BANK_READ'),
    ('ACHAT','PURCHASE_READ'), ('ACHAT','PURCHASE_WRITE'), ('ACHAT','INVOICE_READ'), ('ACHAT','INVOICE_WRITE'),
    ('CHEF_PROJET','PURCHASE_READ'), ('CHEF_PROJET','PURCHASE_WRITE'), ('CHEF_PROJET','INVOICE_READ'),
    ('CONDUCTEUR','PURCHASE_READ'),
    ('BUREAU','PURCHASE_READ')) as g(code, perm)
  join role r on r.code = g.code and (r.org_id is null or r.code = 'OWNER')
on conflict (role_id, permission_id) do nothing;

delete from role_permission rp using role r,
  (values
    ('FINANCE','STOCK_VIEW'), ('FINANCE','STOCK_MOVE'), ('COMPTABLE_EXT','STOCK_VIEW'),
    ('ACHAT','CASH_READ'), ('ACHAT','CASH_DRAFT'), ('ACHAT','CASH_SUBMIT'),
    ('BUREAU','STOCK_VIEW'), ('BUREAU','CASH_READ'),
    ('INGENIEUR','STOCK_VIEW'), ('HSE','STOCK_VIEW'), ('DOC_CTRL','STOCK_VIEW'),
    ('QA','STOCK_VIEW'), ('QA','CASH_READ')) as g(code, perm)
 where r.id = rp.role_id and r.org_id is null and r.code = g.code and rp.permission_id = g.perm;

-- 3. Roles created by a company ------------------------------------------------------------------------------------------
-- Orders and invoices: only with STOCK_VIEW (what opened them before) and a job that needs them (CASH_READ or STOCK_MOVE).
with before_rights as (
    select r.id, r.org_id, r.label, r.scope_type,
           bool_or(rp.permission_id = 'STOCK_VIEW') as stock_view, bool_or(rp.permission_id = 'STOCK_MOVE') as stock_move,
           bool_or(rp.permission_id = 'CASH_READ') as cash_read
      from role r join role_permission rp on rp.role_id = r.id
     where r.org_id is not null and r.code <> 'OWNER'
     group by r.id, r.org_id, r.label, r.scope_type),
added as (
    insert into role_permission (role_id, permission_id)
    select b.id, p.perm
      from before_rights b
      cross join lateral (values
          ('PURCHASE_READ',  b.stock_view and (b.cash_read or b.stock_move)),
          ('INVOICE_READ',   b.stock_view and (b.cash_read or b.stock_move)),
          ('PURCHASE_WRITE', b.stock_view and b.stock_move),
          ('INVOICE_WRITE',  b.stock_view and b.stock_move),
          ('BANK_READ',      b.cash_read and b.scope_type = 'ALL')) as p(perm, given)
     where p.given
    on conflict (role_id, permission_id) do nothing
    returning role_id, permission_id)
insert into event_log (org_id, action, entity_type, entity_id, details)
select b.org_id, 'ROLE_RIGHTS_SPLIT', 'role', b.id,
       jsonb_build_object('role', b.label, 'added', coalesce((select jsonb_agg(a.permission_id order by a.permission_id)
                                                               from added a where a.role_id = b.id), '[]'::jsonb),
                          'reason', 'Commandes, factures et banques ont maintenant leurs propres droits')
  from before_rights b
 where b.stock_view or b.cash_read;

-- 4. Rules ---------------------------------------------------------------------------------------------------------------
-- Invoker rights: RLS still keeps every company to its own rows.
create or replace function hydra_has_permission(p_user uuid, p_perm text) returns boolean
  language sql stable as $$
  select exists (select 1 from app_user u where u.id = p_user and u.is_owner)
      or exists (select 1 from user_role ur join role_permission rp on rp.role_id = ur.role_id and rp.permission_id = p_perm
                  where ur.user_id = p_user)
$$;

-- The same chantier rule (V63) for a tool that several jobs use.
create or replace function hydra_sees_project_any(p_project uuid, p_user uuid, variadic p_perms text[]) returns boolean
  language sql stable as $$
  select exists (select 1 from unnest(p_perms) as x(perm) where hydra_sees_project(p_project, p_user, x.perm))
$$;

-- A cash box: the box of a chantier I see, the box I hold, or a company account with BANK_READ.
create or replace function hydra_sees_pot(p_pot uuid, p_user uuid) returns boolean
  language sql stable as $$
  select exists (select 1 from cash_pot c
                  where c.id = p_pot
                    and (c.holder_id = p_user
                         or case when c.type = 'PROJECT' then hydra_sees_project(c.project_id, p_user, 'CASH_READ')
                                 else hydra_has_permission(p_user, 'BANK_READ') end))
$$;

-- A movement: the one of a chantier I see; without a chantier, BANK_READ, its author, or a box I see.
create or replace function hydra_sees_money(p_project uuid, p_from uuid, p_to uuid, p_author uuid, p_user uuid) returns boolean
  language sql stable as $$
  select case when p_project is not null then hydra_sees_project(p_project, p_user, 'CASH_READ')
              else p_author = p_user or hydra_has_permission(p_user, 'BANK_READ')
                   or hydra_sees_pot(p_from, p_user) or hydra_sees_pot(p_to, p_user) end is true
$$;

-- An approval: who started it, who decides or decided in it, or who may see its subject on this chantier.
create or replace function hydra_sees_process(p_instance uuid, p_user uuid) returns boolean
  language sql stable as $$
  select exists (
    select 1 from process_instance i
     where i.id = p_instance
       and (i.created_by = p_user
            or exists (select 1 from app_user u where u.id = p_user and u.is_owner)
            or exists (select 1 from process_step_instance s
                        where s.instance_id = i.id and (s.assignee_user_id = p_user or s.completed_by = p_user))
            or exists (select 1 from process_step_instance s
                         join role r on r.code = s.assignee_role
                         join user_role ur on ur.role_id = r.id and ur.user_id = p_user
                        where s.instance_id = i.id
                          and (r.scope_type = 'ALL' or exists (select 1 from project_member pm
                                                                where pm.project_id = i.project_id and pm.user_id = p_user)))
            or (hydra_sees_project(i.project_id, p_user, 'PROJECT_READ')
                and hydra_has_permission(p_user, case i.subject_type when 'CASH_MOVEMENT' then 'CASH_READ'
                                                                     when 'PURCHASE_ORDER' then 'PURCHASE_READ'
                                                                     else 'PROJECT_READ' end))))
$$;

grant execute on function hydra_has_permission(uuid, text) to hydra_app;
grant execute on function hydra_sees_project_any(uuid, uuid, text[]) to hydra_app;
grant execute on function hydra_sees_pot(uuid, uuid) to hydra_app;
grant execute on function hydra_sees_money(uuid, uuid, uuid, uuid, uuid) to hydra_app;
grant execute on function hydra_sees_process(uuid, uuid) to hydra_app;

-- 5. Folders that exist already: readers are added, nobody is removed. Same rows as FolderAccessService.MATRIX. ----------------
-- Top folders only: a folder without rows of its own follows its parent (V46). A folder that has no reader yet is left to
-- seedDefaults, which gives it the whole matrix; 08 had no matrix before, so it gets its whole list here.
insert into folder_access (folder_id, role_code, can_read, can_upload, can_download, can_approve, can_delete)
select f.id, m.role_code, true, m.up, true, m.full_rights, m.full_rights
  from (values ('01','BUREAU',true,false), ('03','BUREAU',true,false), ('05','COMPTABLE_EXT',false,false), ('06','COMPTABLE_EXT',false,false),
               ('07','CHEF_CHANTIER',true,false), ('08','OWNER',true,true), ('08','HSE',true,false),
               ('08','CHEF_PROJET',true,false), ('08','CONDUCTEUR',true,false)) as m(prefix, role_code, up, full_rights)
  join doc_folder f on f.parent_id is null and left(f.code, 2) = m.prefix
 where (m.prefix = '08' or exists (select 1 from folder_access a where a.folder_id = f.id))
   and not exists (select 1 from folder_access a where a.folder_id = f.id and a.role_code = m.role_code);

-- 6. The rights are read at login -------------------------------------------------------------------------------------------
delete from spring_session;
