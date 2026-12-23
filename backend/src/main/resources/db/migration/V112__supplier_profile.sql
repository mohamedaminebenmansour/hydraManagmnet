-- V112 — T92: a supplier in a few seconds, completed later (docs/modules/cash/fournisseur-rapide.md, D219).
--   1. party: several roles, usual terms, who to call, blocked with a reason.
--   2. company_profile.buyers_create_party: may the people who order or enter invoices create a supplier? ON (owner's yes of 23/12/2026); the gérant can switch it off.

alter table party add column if not exists is_supplier          boolean not null default false;
alter table party add column if not exists is_sub               boolean not null default false;
alter table party add column if not exists sells                text;
alter table party add column if not exists contact_name         text;
alter table party add column if not exists email                text;
alter table party add column if not exists payment_days         integer check (payment_days between 0 and 365);
alter table party add column if not exists payment_end_of_month boolean not null default false;
alter table party add column if not exists usual_tva            numeric(5,2) check (usual_tva between 0 and 100);
alter table party add column if not exists blocked_at           timestamptz;
alter table party add column if not exists blocked_by           uuid references app_user(id);
alter table party add column if not exists blocked_reason       text;
alter table party add constraint chk_party_blocked check ((blocked_at is null) = (blocked_reason is null));

update party set is_supplier = type = 'SUPPLIER', is_sub = type = 'SUB' where type in ('SUPPLIER', 'SUB');

-- « type » stays the main role; the main role is always one of the roles, whoever writes the row.
create or replace function hydra_party_roles() returns trigger language plpgsql as $$
begin
  if new.type = 'SUPPLIER' then new.is_supplier := true; end if;
  if new.type = 'SUB' then new.is_sub := true; end if;
  return new;
end $$;
drop trigger if exists party_roles on party;
create trigger party_roles before insert or update of type, is_supplier, is_sub on party
  for each row execute function hydra_party_roles();

alter table company_profile add column if not exists buyers_create_party boolean not null default true;
