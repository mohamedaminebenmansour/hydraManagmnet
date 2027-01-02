-- T459 (docs/modules/purchase/corriger-une-facture.md CF1 to CF8): a wrong invoice is replaced by a right one. The old one stays, cancelled, and its payments follow.
alter table facture add column corrects_id uuid references facture(id);
alter table facture add column correct_reason text;
alter table facture add constraint chk_facture_corrects check (corrects_id is null and correct_reason is null or corrects_id <> id and credit_of is null and length(trim(correct_reason)) between 3 and 300);
create unique index uq_facture_corrects on facture (corrects_id) where corrects_id is not null;
comment on column facture.corrects_id is 'T459: the invoice that this one replaces. That one is cancelled and stays readable.';

-- The last correction of an invoice: a payment that names the old one reads the right one.
create or replace function hydra_invoice_now(p_invoice uuid) returns uuid language sql stable set search_path = public as $$
  with recursive next as (
    select p_invoice as id, 0 as step
    union all select f.id, n.step + 1 from next n join facture f on f.corrects_id = n.id where n.step < 50)
  select id from next order by step desc limit 1
$$;

-- The share of a validated payment never changes (V70), but it follows a correction: the same payment, the invoice that replaces the old one, never more money.
-- A share that the right invoice does not need is taken away: the payment then says what no invoice explains.
create or replace function hydra_allocation_guard() returns trigger language plpgsql as $$
declare v_status text;
begin
  select status into v_status from cash_movement where id = old.movement_id;
  if v_status is not null and v_status <> 'DRAFT' then
    if exists (select 1 from facture o join facture n on n.corrects_id = o.id where o.id = old.facture_id and o.status = 'VALIDATED' and n.status = 'DRAFT'
                 and (tg_op = 'DELETE' or n.id = new.facture_id)) then
      if tg_op = 'DELETE' then return old; end if;
      if new.amount <= old.amount and to_jsonb(new) - array['facture_id', 'amount'] = to_jsonb(old) - array['facture_id', 'amount'] then return new; end if;
    end if;
    raise exception 'HYDRA:CASH_LOCKED:Paiement validé : son lien avec la facture ne change plus. Utilisez « Contre-passer ».';
  end if;
  return case when tg_op = 'DELETE' then old else new end;
end $$;

-- The text of V116, and the tax withheld follows the correction too.
create or replace function hydra_withholding_guard() returns trigger language plpgsql as $$
declare
  v_status text;
  v_free text[];
begin
  if tg_table_name = 'payment_withholding' then
    select status into v_status from cash_movement where id = case when tg_op = 'INSERT' then new.movement_id else old.movement_id end;
    if v_status is null or v_status = 'DRAFT' then return case when tg_op = 'DELETE' then old else new end; end if;
    -- validated: only its invoice, when it arrives later or when it is corrected, and its certificate
    v_free := array['certificate_id'] || case when tg_op = 'UPDATE' and (old.facture_id is null or exists (select 1 from facture n where n.id = new.facture_id and n.corrects_id = old.facture_id and n.status = 'DRAFT'))
                                              then array['facture_id'] else array[]::text[] end;
    if tg_op <> 'UPDATE' or to_jsonb(new) - v_free is distinct from to_jsonb(old) - v_free then
      raise exception 'HYDRA:WITHHOLDING_LOCKED:Paiement validé : sa retenue ne change plus. Contre-passez le paiement, puis refaites-le.';
    end if;
    return new;
  end if;
  v_free := array['cancelled_at', 'cancelled_by', 'cancel_reason'];
  if tg_op = 'DELETE' or old.cancelled_at is not null
     or ((to_jsonb(new) - v_free) is distinct from (to_jsonb(old) - v_free)
         and not (coalesce(current_setting('hydra.party_merge', true), '') = 'on' and (to_jsonb(new) - v_free - 'party_id') is not distinct from (to_jsonb(old) - v_free - 'party_id'))) then
    raise exception 'HYDRA:WITHHOLDING_LOCKED:Ce qui est enregistré ne se modifie pas : annulez-le, puis saisissez-le à nouveau.';
  end if;
  return new;
end $$;
grant execute on function hydra_invoice_now(uuid) to hydra_app;

-- A ticket paid by a relevé has no bon (docs/modules/cash/bon-remplace.md BR9): its payment, once reversed, is done again one time, and the new one names it.
alter table cash_movement add column redoes_id uuid references cash_movement(id);
create index ix_cash_movement_redoes on cash_movement (redoes_id) where redoes_id is not null;
comment on column cash_movement.redoes_id is 'T459: the reversed ticket that this payment does again. Null for a bon: payment_voucher.replaces_id says it.';
