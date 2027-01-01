-- T432 (docs/modules/cash/bon-a-la-main.md): a company may keep its own paper bon. Its number is then the number of the payment.

-- 1. The choice of the company. false: HYDRA makes the bon, as before.
alter table payment_voucher_setting add column own_paper boolean not null default false;
comment on column payment_voucher_setting.own_paper is 'The company writes its own bon by hand: the number typed is the number of the bon.';

-- 2. One bon has one number: the one of HYDRA, or the one printed on the paper of the company. No hole in the numbers of HYDRA.
--    Not unique: two sites may each have their book. The same number twice is said by the check PAY_PAPER.
alter table payment_voucher alter column number drop not null;
alter table payment_voucher add column own_number varchar(60);
alter table payment_voucher add constraint chk_payment_voucher_number check (num_nonnulls(number, own_number) = 1);
comment on column payment_voucher.own_number is 'The number printed on the paper written by hand. Written once (hydra_payment_voucher_guard).';

-- 3. Everybody reads the number here. A paper written by hand IS the bon: the line of the bank proves the money, not the paper, so its photo stays asked.
create or replace view payment_voucher_state with (security_invoker = true) as
select v.org_id, v.id as voucher_id, v.movement_id, coalesce(v.own_number, v.number)::text as number, v.mode_label, v.proof, v.details,
       v.document_id, v.proof_document_id, v.proof_at, s.state,
       case when s.state <> 'PAID' then '{}'::text[] else array_remove(array[
         case when v.proof <> 'NONE' and v.proof_document_id is null
                   and (v.own_number is not null or not exists (select 1 from bank_seen b where b.movement_id = m.id))
                   -- A voucher photographed on site (V1.8) is already a proof.
                   and not exists (select 1 from site_entry e join site_media p on p.entry_id = e.id where e.movement_id = m.id)
              then v.proof end,
         case when exists (select 1 from party y where y.id = m.party_id and y.type = 'SUPPLIER')
                   and m.amount > (select coalesce(sum(a.amount), 0) from payment_allocation a where a.movement_id = m.id)
              then 'INVOICE' end], null) end as missing,
       v.own_number is not null as own_paper
  from payment_voucher v
  join cash_movement m on m.id = v.movement_id
 cross join lateral (select case
         when m.status = 'VOID' or exists (select 1 from cash_movement r where r.reverses_id = m.id) then 'CANCELLED'
         when m.status = 'POSTED' then 'PAID'
         when exists (select 1 from process_instance i where i.id = m.process_instance_id and i.status = 'RUNNING') then 'PENDING'
         else 'REFUSED' end as state) s;
