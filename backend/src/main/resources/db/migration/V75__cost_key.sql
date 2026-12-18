-- V75 — V1.7 (docs/modules/couts.md, `46` §2, `35` ART-01…05, D147): the cost key. Every expense says where it belongs
-- (chantier or « Siège »; lot, article, site costs or outside the bordereau) and what it is (nature).
--   1. cost_key: the shares chosen on an order, an invoice or a payment without invoice (total 100 %);
--   2. cost_document: what each document commits, costs and pays, counted once;
--   3. cost_part: the documents cut by their key. No key = the key of the order (chosen once, never typed again);
--   4. permissions COST_READ and COST_ASSIGN.

-- 1. Key --------------------------------------------------------------------------------------------------------------
create table if not exists cost_key (
  id            uuid primary key default gen_random_uuid(),
  org_id        uuid not null references organization(id),
  bc_id         uuid references purchase_order(id) on delete cascade,
  facture_id    uuid references facture(id) on delete cascade,
  movement_id   uuid references cash_movement(id) on delete cascade,
  doc_id        uuid generated always as (coalesce(bc_id, facture_id, movement_id)) stored,
  project_id    uuid not null references project(id),     -- another chantier than the document's = shared cost
  place         text not null check (place in ('LOT', 'SITE', 'OUT', 'COMPANY')),
  lot           text,
  article_key   text,                                      -- stable when the bordereau gets a new version (ART-04)
  article_label text,
  nature        text not null check (nature in ('MATERIAUX', 'MATERIEL', 'SOUS_TRAITANCE', 'MAIN_OEUVRE', 'TRANSPORT',
                                                'LOCATION', 'CARBURANT', 'LABO', 'FRAIS_GENERAUX', 'DIVERS')),
  percent       numeric(9,6) not null check (percent > 0 and percent <= 100),
  created_by    uuid references app_user(id),
  created_at    timestamptz not null default now(),
  constraint chk_cost_key_one_doc check (num_nonnulls(bc_id, facture_id, movement_id) = 1),
  constraint chk_cost_key_lot check ((place = 'LOT') = (lot is not null) and (article_key is null or place = 'LOT'))
);
create index if not exists ix_cost_key_doc on cost_key (org_id, doc_id);
create index if not exists ix_cost_key_bc on cost_key (bc_id) where bc_id is not null;
create index if not exists ix_cost_key_facture on cost_key (facture_id) where facture_id is not null;
create index if not exists ix_cost_key_movement on cost_key (movement_id) where movement_id is not null;

alter table cost_key enable row level security;
alter table cost_key force row level security;
drop policy if exists tenant_isolation on cost_key;
create policy tenant_isolation on cost_key for all
  using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
select hydra_enable_history('cost_key');

-- The lots and articles of the active bordereau. A file with one sheet has the same first title everywhere: the lots
-- are then the titles of the second level.
create or replace view bordereau_article with (security_invoker = true) as
select x.org_id, x.project_id, x.lot,
       upper(regexp_replace(array_to_string(x.section_path, '/') || '|' || coalesce(nullif(trim(x.article_no), ''), x.designation),
                            '\s+', ' ', 'g')) as article_key,
       concat_ws(' — ', nullif(trim(x.article_no), ''), x.designation) as article_label,
       x.sort_order, x.quantity * x.unit_price as amount
  from (select l.org_id, v.project_id, l.section_path, l.article_no, l.designation, l.sort_order, l.quantity, l.unit_price,
               coalesce(case when min(l.section_path[1]) over w is not distinct from max(l.section_path[1]) over w
                             then l.section_path[2] end, l.section_path[1], 'Sans titre') as lot
          from bordereau_version v join bordereau_line l on l.version_id = v.id
         where v.status = 'ACTIVE'
        window w as (partition by v.id)) x
 where x.unit_price is not null or x.quantity is not null;
grant select on bordereau_article to hydra_app;

-- 2. Documents ----------------------------------------------------------------------------------------------------------
-- committed: a confirmed order, or what was spent without an order. cost: a validated invoice, or a payment without one.
-- All without VAT, except a payment without invoice: its VAT is not known. paid: the same share of the cost as was paid.
create or replace view cost_document with (security_invoker = true) as
with invoice as (
  select f.*, round(coalesce(f.amount_ht, f.amount_ttc - f.amount_tva,
                    (select nullif(sum(l.line_ht), 0) from facture_line l where l.facture_id = f.id), f.amount_ttc, 0), 3) as ht
    from facture f where f.status = 'VALIDATED'
), orders as (
  select po.*, coalesce((select sum(l.qty_ordered * l.unit_price) from purchase_order_line l where l.purchase_order_id = po.id), 0) as ht,
         exists (select 1 from purchase_order_line l where l.purchase_order_id = po.id and l.unit_price is null) as unpriced
    from purchase_order po where po.status in ('CONFIRMED', 'CLOSED')
)
select po.org_id, po.project_id, 'BC'::text as kind, po.id, coalesce(po.number, po.reference) as reference,
       po.ordered_at as doc_date, po.supplier_party_id as party_id,
       greatest(po.ht, (select coalesce(sum(i.ht), 0) from invoice i where i.bc_id = po.id)) as committed,
       0::numeric as cost, 0::numeric as paid, po.replaces_id as from1, null::uuid as from2, null::text as nature, po.unpriced
  from orders po
union all
select f.org_id, f.project_id, 'FACTURE', f.id, f.reference, f.invoice_date, f.supplier_party_id,
       case when o.id is null then f.ht else 0 end, f.ht,
       case when b.net_to_pay > 0 then f.ht * b.paid / b.net_to_pay else 0 end,
       f.bc_id, po.replaces_id, null, false
  from invoice f
  join facture_balance b on b.facture_id = f.id
  left join purchase_order po on po.id = f.bc_id
  left join orders o on o.id = f.bc_id
union all
select m.org_id, coalesce(hydra_cash_project(m.project_id, m.from_pot_id, m.to_pot_id), s.id), 'MOVEMENT', m.id,
       coalesce(m.number, m.label), m.movement_date, m.party_id, m.amount - a.linked, m.amount - a.linked, m.amount - a.linked,
       null, null, m.nature, false
  from cash_movement m
 cross join lateral (select coalesce(sum(x.amount), 0) as linked from payment_allocation x where x.movement_id = m.id) a
  left join project s on s.org_id = m.org_id and s.kind = 'SIEGE'
 where m.status = 'POSTED' and m.movement_type = 'OUT' and m.money_kind = 'REAL' and m.reverses_id is null
   and m.amount > a.linked and coalesce(m.nature, '') not in ('ALIM_CAISSE', 'ECART_CAISSE')
   and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED');
grant select on cost_document to hydra_app;

-- 3. Parts --------------------------------------------------------------------------------------------------------------
-- A payment without key keeps its nature: that is enough on the « Siège » and on a chantier without bordereau, so a
-- small company has nothing more to type. Otherwise place = 'TODO' (« À imputer »).
create or replace view cost_part with (security_invoker = true) as
select d.org_id, d.kind, d.id, d.reference, d.doc_date, d.party_id, d.unpriced,
       coalesce(k.project_id, d.project_id) as project_id,
       coalesce(k.place, case when d.nature is null then 'TODO'
                              when p.kind = 'SIEGE' then 'COMPANY'
                              when exists (select 1 from bordereau_version v where v.project_id = p.id and v.status = 'ACTIVE') then 'TODO'
                              else 'OUT' end) as place,
       k.lot, k.article_key, k.article_label, coalesce(k.nature, d.nature) as nature,
       coalesce(k.percent, 100) as percent, k.doc_id is not null and k.doc_id <> d.id as inherited,
       d.committed * coalesce(k.percent, 100) / 100 as committed,
       d.cost * coalesce(k.percent, 100) / 100 as cost,
       d.paid * coalesce(k.percent, 100) / 100 as paid
  from cost_document d
  join project p on p.id = d.project_id
  left join lateral (select x.doc_id from cost_key x where x.org_id = d.org_id and x.doc_id in (d.id, d.from1, d.from2)
                      order by case x.doc_id when d.id then 1 when d.from1 then 2 else 3 end limit 1) o on true
  left join cost_key k on k.org_id = d.org_id and k.doc_id = o.doc_id;
grant select on cost_part to hydra_app;

-- 4. Permissions ----------------------------------------------------------------------------------------------------------
insert into permission (id, description) values
 ('COST_READ', 'Voir les coûts par lot des chantiers'),
 ('COST_ASSIGN', 'Imputer les dépenses (chantier, lot, article, nature)')
on conflict (id) do nothing;
insert into role_permission (role_id, permission_id)
select r.id, p.id from role r cross join permission p
 where (p.id = 'COST_READ' and r.code in ('OWNER', 'DIRECTION', 'FINANCE', 'CHEF_PROJET', 'CONDUCTEUR', 'COMPTABLE_EXT'))
    or (p.id = 'COST_ASSIGN' and r.code in ('OWNER', 'FINANCE', 'CHEF_PROJET', 'CONDUCTEUR', 'ACHAT'))
on conflict (role_id, permission_id) do nothing;
