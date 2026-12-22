-- V97 — T37 A12 (docs/modules/cash/compte-courant.md, D180): the current account of a partner or of a sister company.
-- It is a pocket like the others, so every rule of the ledger applies (number, lock, approval, reversal), but it holds no money:
-- its balance is a debt. Negative = the company owes; positive = the company is owed. It never enters « banks + boxes ».
alter table cash_pot add column if not exists current_of text;
alter table cash_pot drop constraint if exists cash_pot_type_check;
alter table cash_pot add constraint cash_pot_type_check check (type in ('COMPANY', 'PROJECT', 'BANK', 'CURRENT'));
alter table cash_pot drop constraint if exists chk_cash_pot_current;
alter table cash_pot add constraint chk_cash_pot_current check (
  (type = 'CURRENT') = (current_of is not null)
  and (current_of is null or current_of in ('ASSOCIATE', 'COMPANY'))
  -- Nobody counts it, holds it or gives it a chantier.
  and (type <> 'CURRENT' or (project_id is null and holder_id is null and count_every_days is null and rib is null)));
create unique index if not exists uq_cash_pot_current_name on cash_pot (org_id, lower(name)) where type = 'CURRENT' and active;
