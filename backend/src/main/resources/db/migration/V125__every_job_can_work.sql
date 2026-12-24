-- T110 to T113 (D236 to D239, docs/core/ACCESS-MATRIX.md §3): before the trial, each job has the rights of its daily work.
--   1. two rights: the prices of the client's contract, and the quality tests;
--   2. two ready-made roles: Magasinier and Métreur;
--   3. rights added to roles that exist;
--   4. folders of the two new roles;
--   5. everybody signs in again.

-- 1. Rights ---------------------------------------------------------------------------------------------------------------
insert into permission (id, description) values
 ('CLIENT_PRICE_READ', 'Voir les prix du client : bordereau et montant du marché'),
 ('QUALITY_WRITE',     'Enregistrer les essais de qualité et dire quels essais un article demande')
on conflict (id) do nothing;

-- 2. Roles ----------------------------------------------------------------------------------------------------------------
insert into role (org_id, code, label, scope_type)
select null::uuid, v.code, v.label, 'ASSIGNED'
  from (values ('MAGASIN', 'Magasinier'), ('METREUR', 'Métreur')) as v(code, label)
 where not exists (select 1 from role r where r.org_id is null and r.code = v.code);

-- 3. Who gets what ----------------------------------------------------------------------------------------------------------
insert into role_permission (role_id, permission_id)
select r.id, g.perm
  from (values
    ('OWNER','CLIENT_PRICE_READ'), ('DIRECTION','CLIENT_PRICE_READ'), ('FINANCE','CLIENT_PRICE_READ'), ('COMPTABLE_EXT','CLIENT_PRICE_READ'),
    ('CHEF_PROJET','CLIENT_PRICE_READ'), ('CONDUCTEUR','CLIENT_PRICE_READ'), ('BUREAU','CLIENT_PRICE_READ'), ('METREUR','CLIENT_PRICE_READ'),
    ('OWNER','QUALITY_WRITE'), ('QA','QUALITY_WRITE'),
    -- who sees a problem on the site says it
    ('CHEF_CHANTIER','TICKET_WRITE'), ('QA','TICKET_WRITE'), ('HSE','TICKET_READ'), ('HSE','TICKET_WRITE'), ('HSE','STOP_DECLARE'),
    -- the old cash file is read by who takes the money over
    ('FINANCE','CTL_READ'),
    ('MAGASIN','PROJECT_READ'), ('MAGASIN','DOCUMENT_READ'), ('MAGASIN','DOCUMENT_UPLOAD'), ('MAGASIN','STOCK_VIEW'), ('MAGASIN','STOCK_MOVE'), ('MAGASIN','STOCK_ADMIN'),
    ('MAGASIN','FIELD_CREATE'), ('MAGASIN','TICKET_READ'), ('MAGASIN','TICKET_WRITE'),
    ('METREUR','PROJECT_READ'), ('METREUR','DOCUMENT_READ'), ('METREUR','DOCUMENT_UPLOAD'), ('METREUR','DOCUMENT_DOWNLOAD'),
    ('METREUR','MARKET_READ'), ('METREUR','MARKET_WRITE'), ('METREUR','SUBCONTRACT_READ'), ('METREUR','SUBCONTRACT_WRITE'),
    ('METREUR','FIELD_CREATE'), ('METREUR','FIELD_CHECK'), ('METREUR','TICKET_READ'), ('METREUR','TICKET_WRITE')) as g(code, perm)
  join role r on r.code = g.code and (r.org_id is null or r.code = 'OWNER')
on conflict (role_id, permission_id) do nothing;

-- A role made by a company keeps the prices when its job is the contract or the bordereau.
insert into role_permission (role_id, permission_id)
select distinct rp.role_id, 'CLIENT_PRICE_READ'
  from role_permission rp join role r on r.id = rp.role_id
 where r.org_id is not null and rp.permission_id in ('MARKET_READ', 'PROJECT_WRITE')
on conflict (role_id, permission_id) do nothing;

-- 4. Folders that exist already: same rows as FolderAccessService.MATRIX. ---------------------------------------------------
insert into folder_access (folder_id, role_code, can_read, can_upload, can_download, can_approve, can_delete)
select f.id, m.role_code, true, true, true, false, false
  from (values ('02','METREUR'), ('03','METREUR'), ('03','MAGASIN')) as m(prefix, role_code)
  join doc_folder f on f.parent_id is null and left(f.code, 2) = m.prefix
 where exists (select 1 from folder_access a where a.folder_id = f.id)
   and not exists (select 1 from folder_access a where a.folder_id = f.id and a.role_code = m.role_code);

-- 5. The rights are read at login -------------------------------------------------------------------------------------------
delete from spring_session;
