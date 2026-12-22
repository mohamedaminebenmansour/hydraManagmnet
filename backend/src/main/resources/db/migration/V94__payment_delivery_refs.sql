-- V94 — T37 A4 (docs/modules/cash/bon-de-livraison.md BL1–BL6, D173).
-- The delivery notes a payment pays, as written on the supplier's paper. Frozen once validated: hydra_cash_guard already
-- refuses any column that is not in its list of open ones.

alter table cash_movement add column if not exists delivery_refs text[];
comment on column cash_movement.delivery_refs is
  'BL1: numbers of the supplier''s delivery notes paid by this movement, as written on the paper. Null = none given.';
alter table cash_movement drop constraint if exists chk_cash_movement_delivery_refs;
alter table cash_movement add constraint chk_cash_movement_delivery_refs
  check (delivery_refs is null or cardinality(delivery_refs) between 1 and 20);

-- BL3: « BL-0045 », « bl 45 » and « N° 45 » are one paper. The only place where two numbers are compared.
create or replace function hydra_bl_key(p_ref text) returns text language sql immutable as $$
  select regexp_replace(regexp_replace(upper(regexp_replace(coalesce(p_ref, ''), '[^0-9A-Za-z]', '', 'g')),
                                       '^(BL|BON|NO|N)+(?=[0-9])', ''), '^0+(?=.)', '')
$$;
comment on function hydra_bl_key(text) is 'BL3: the form under which two delivery note numbers are compared.';

-- BL5: the delivery an invoice bills, in one place for the money module.
create or replace view facture_delivery_ref with (security_invoker = true) as
  select f.org_id, f.id as facture_id, b.reference as delivery_ref
    from facture f join bon_livraison b on b.id = f.bl_id and b.org_id = f.org_id
   where nullif(trim(b.reference), '') is not null;
