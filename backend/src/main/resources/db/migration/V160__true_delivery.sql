-- V160 — T143 (docs/modules/stock/suivi-materiel.md MV5 to MV9, MV29; D285): what really arrived.
--   1. a place can be a holder: a subcontractor on one chantier;
--   2. a line says what the paper says and what was refused; qty_received stays what is accepted, so every page that reads it is right;
--   3. one truck divided between several places;
--   4. who signed, the day of the delivery, who confirmed, who asked the supplier for what is missing;
--   5. a family « à compter »: its quantity is typed, never agreed in one press.
-- Old deliveries keep empty columns: « non dit », nothing to confirm, nothing missing.

-- 1. Holder ---------------------------------------------------------------------------------------------------------------
alter table stock_location add column party_id uuid references party(id);
alter table stock_location drop constraint stock_location_type_check;
alter table stock_location drop constraint chk_location_central_no_project;
alter table stock_location add constraint stock_location_type_check check (type in ('CENTRAL', 'SITE', 'HOLDER'));
alter table stock_location add constraint chk_location_shape check (
     type = 'CENTRAL' and project_id is null and party_id is null
  or type = 'SITE' and project_id is not null and party_id is null
  or type = 'HOLDER' and project_id is not null and party_id is not null);
create unique index uq_stock_location_holder on stock_location (org_id, project_id, party_id) where type = 'HOLDER' and active;
create index ix_stock_location_party on stock_location (party_id) where party_id is not null;
comment on column stock_location.party_id is 'HOLDER: the subcontractor who has the material of this chantier in his hands. The place is made by itself the first time.';

-- 2. Lines ----------------------------------------------------------------------------------------------------------------
alter table bon_livraison_line drop constraint bon_livraison_line_qty_received_check;
alter table bon_livraison_line add column on_paper numeric(18,3) check (on_paper >= 0);
alter table bon_livraison_line add column refused numeric(18,3) not null default 0 check (refused >= 0);
alter table bon_livraison_line add column refuse_reason text check (length(refuse_reason) <= 200);
alter table bon_livraison_line add constraint chk_bl_line_quantity check (qty_received > 0 or qty_received = 0 and coalesce(on_paper, 0) + refused > 0);
alter table bon_livraison_line add constraint chk_bl_line_refused check (refused = 0 or refuse_reason is not null);
comment on column bon_livraison_line.qty_received is 'Accepted: counted less refused. It enters the stock, and the invoice is compared with it.';
comment on column bon_livraison_line.on_paper is 'What the delivery note says. Empty: not said (before V160, or received from a photo).';

-- 3. One truck divided ------------------------------------------------------------------------------------------------------
create table bon_livraison_share (
  id           uuid primary key default gen_random_uuid(),
  org_id       uuid not null references organization(id),
  line_id      uuid not null references bon_livraison_line(id) on delete cascade,
  location_id  uuid not null references stock_location(id),
  quantity     numeric(18,3) not null check (quantity > 0),
  constraint uq_bl_share unique (line_id, location_id)
);
comment on table bon_livraison_share is 'The part of a line that went somewhere else than the place of the delivery. The rest is at bon_livraison.location_id.';
create index ix_bl_share_org on bon_livraison_share (org_id, line_id);
create index ix_bl_share_place on bon_livraison_share (location_id);
alter table bon_livraison_share enable row level security;
alter table bon_livraison_share force row level security;
create policy tenant_isolation on bon_livraison_share for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, delete on bon_livraison_share to hydra_app;
select hydra_enable_history('bon_livraison_share', 'line_id');

-- 4. Who signed -------------------------------------------------------------------------------------------------------------
alter table bon_livraison add column sent_id uuid;
alter table bon_livraison add column delivered_on date;
alter table bon_livraison add column signer text check (signer in ('US', 'SUB'));
alter table bon_livraison add column signer_party_id uuid references party(id);
alter table bon_livraison add column signer_name text check (length(signer_name) <= 80);
alter table bon_livraison add column confirmed_by uuid references app_user(id);
alter table bon_livraison add column confirmed_at timestamptz;
alter table bon_livraison add column claimed_by uuid references app_user(id);
alter table bon_livraison add column claimed_at timestamptz;
alter table bon_livraison add column claim_note text check (length(claim_note) <= 300);
alter table bon_livraison add constraint chk_bl_signer check ((signer is not distinct from 'SUB') = (signer_party_id is not null));
alter table bon_livraison add constraint chk_bl_confirmed check ((confirmed_by is null) = (confirmed_at is null) and (confirmed_at is null or signer = 'SUB'));
alter table bon_livraison add constraint chk_bl_claimed check ((claimed_by is null) = (claimed_at is null));
create unique index uq_bl_sent on bon_livraison (org_id, sent_id) where sent_id is not null;
create index ix_bl_signer_party on bon_livraison (signer_party_id) where signer_party_id is not null;
create index ix_bl_to_confirm on bon_livraison (org_id, project_id) where signer = 'SUB' and confirmed_at is null and status = 'POSTED';
comment on column bon_livraison.sent_id is 'Given by the screen: the same delivery sent twice by a bad network is one delivery.';
comment on column bon_livraison.signer is 'US: one of ours signed. SUB: the subcontractor alone, so one of ours confirms after looking. Empty: not said.';
comment on column bon_livraison.claimed_at is 'The buyer asked the supplier for what the paper says and we did not get.';

-- 5. « À compter » ------------------------------------------------------------------------------------------------------------
alter table item_family add column to_count boolean not null default false;
update item_family set to_count = true where prefix in ('TPE', 'TFO', 'TPV', 'RVA', 'VPA', 'CPT', 'LIM', 'ACI');
comment on column item_family.to_count is 'Costly or easily stolen: at a delivery the counted quantity is typed. The company changes it on « Articles ».';

-- 6. The right ------------------------------------------------------------------------------------------------------------------
insert into permission (id, description) values ('STOCK_CONFIRM', 'Confirmer une livraison signée par un sous-traitant') on conflict (id) do nothing;
insert into role_permission (role_id, permission_id)
select r.id, 'STOCK_CONFIRM' from role r where r.code in ('CHEF_CHANTIER', 'CONDUCTEUR', 'CHEF_PROJET', 'OWNER') on conflict (role_id, permission_id) do nothing;
