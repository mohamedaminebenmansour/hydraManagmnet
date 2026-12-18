-- V72 — bank details (RIB) of suppliers, changed only with a second person (D145, `39` R9 and §9.1-1, `15` NEW_RIB).
-- Payment fraud changes the payee's bank details, not the amount: the control is built together with the field.
--   1. party_rib: every RIB proposed, approved, refused or replaced. One approved and one waiting per third party.
--   2. A RIB is never edited: a change is a new line. Nobody approves their own proposal, except the gérant (recorded).
--   3. cash_movement.party_rib_id: the approved RIB at the moment a bank transfer is posted (the proof of where it went).
--   4. company_profile.require_rib: optional, a company may refuse transfers to a third party without an approved RIB.

create table if not exists party_rib (
  id            uuid primary key default gen_random_uuid(),
  org_id        uuid not null references organization(id),
  party_id      uuid not null references party(id),
  rib           text not null check (rib ~ '^[0-9]{20}$'),
  bank_name     text,
  account_name  text,                                   -- name written on the RIB
  status        text not null default 'PROPOSED' check (status in ('PROPOSED', 'ACTIVE', 'REFUSED', 'CANCELLED', 'REPLACED')),
  reason        text,                                   -- why it changes (required by the service for a change)
  proposed_by   uuid not null references app_user(id),
  proposed_at   timestamptz not null default now(),
  decided_by    uuid references app_user(id),
  decided_at    timestamptz,
  checked_how   text check (checked_how in ('PHONE', 'DOCUMENT', 'IN_PERSON')),
  decision_note text,
  own_approval  boolean not null default false,         -- the gérant approved their own proposal
  replaced_at   timestamptz,
  constraint chk_party_rib_decided check (status not in ('ACTIVE', 'REPLACED')
    or (decided_by is not null and checked_how is not null and (decided_by <> proposed_by or own_approval))),
  constraint chk_party_rib_refused check (status <> 'REFUSED' or (decided_by is not null and decision_note is not null))
);
create unique index if not exists uq_party_rib_active on party_rib (org_id, party_id) where status = 'ACTIVE';
create unique index if not exists uq_party_rib_proposed on party_rib (org_id, party_id) where status = 'PROPOSED';
create index if not exists ix_party_rib_number on party_rib (org_id, rib) where status in ('ACTIVE', 'PROPOSED');
create index if not exists ix_party_rib_party on party_rib (party_id, proposed_at desc);

alter table party_rib enable row level security;
alter table party_rib force row level security;
drop policy if exists tenant_isolation on party_rib;
create policy tenant_isolation on party_rib for all
  using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
select hydra_enable_history('party_rib');

create or replace function hydra_party_rib_guard() returns trigger language plpgsql as $$
declare
  v_open text[] := array['status', 'decided_by', 'decided_at', 'checked_how', 'decision_note', 'own_approval', 'replaced_at'];
begin
  if tg_op = 'DELETE' then
    raise exception 'HYDRA:RIB_LOCKED:Un RIB ne se supprime pas : proposez le nouveau, l''ancien reste dans l''historique.';
  end if;
  -- F4 merge of duplicate third parties: the party id and nothing else.
  if coalesce(current_setting('hydra.party_merge', true), '') = 'on'
     and to_jsonb(new) - 'party_id' = to_jsonb(old) - 'party_id' then
    return new;
  end if;
  if to_jsonb(new) - v_open is distinct from to_jsonb(old) - v_open then
    raise exception 'HYDRA:RIB_LOCKED:Un RIB ne se modifie pas : proposez le nouveau.';
  end if;
  if not (old.status = 'PROPOSED' and new.status in ('ACTIVE', 'REFUSED', 'CANCELLED'))
     and not (old.status = 'ACTIVE' and new.status = 'REPLACED') then
    raise exception 'HYDRA:RIB_LOCKED:Ce RIB a déjà été traité.';
  end if;
  if old.status = 'ACTIVE' and (to_jsonb(new) - array['status', 'replaced_at']) is distinct from (to_jsonb(old) - array['status', 'replaced_at']) then
    raise exception 'HYDRA:RIB_LOCKED:Un RIB validé ne se modifie pas.';
  end if;
  return new;
end $$;
drop trigger if exists party_rib_guard on party_rib;
create trigger party_rib_guard before update or delete on party_rib
  for each row execute function hydra_party_rib_guard();

alter table company_profile add column if not exists require_rib boolean not null default false;

alter table cash_movement add column if not exists party_rib_id uuid references party_rib(id);
create index if not exists ix_cash_movement_party_rib on cash_movement (party_rib_id) where party_rib_id is not null;

-- Every way of posting a draft passes here (by hand or at the end of the visa).
create or replace function hydra_movement_rib() returns trigger language plpgsql as $$
begin
  if old.status = 'DRAFT' and new.status = 'POSTED' and new.movement_type = 'OUT'
     and new.payment_mode = 'VIREMENT' and new.party_id is not null then
    select r.id into new.party_rib_id from party_rib r
     where r.org_id = new.org_id and r.party_id = new.party_id and r.status = 'ACTIVE';
    if new.party_rib_id is null
       and exists (select 1 from company_profile c where c.org_id = new.org_id and c.require_rib) then
      raise exception 'HYDRA:RIB_REQUIRED:Ce tiers n''a pas de RIB validé : le virement ne peut pas être enregistré.';
    end if;
  end if;
  return new;
end $$;
drop trigger if exists cash_movement_rib on cash_movement;
create trigger cash_movement_rib before update of status on cash_movement
  for each row execute function hydra_movement_rib();

insert into permission (id, description) values
 ('RIB_APPROVE', 'Valider le RIB d''un fournisseur ou sous-traitant (deuxième personne)')
on conflict (id) do nothing;
insert into role_permission (role_id, permission_id)
select r.id, 'RIB_APPROVE' from role r where r.code = 'OWNER'
on conflict (role_id, permission_id) do nothing;
