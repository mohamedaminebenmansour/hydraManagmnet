-- V195 — T285 to T287 (docs/modules/proof/README.md, D344 to D346): a paper that asks for money keeps the list of the site entries behind it.
-- The quantity stays the one that a person typed: this table proves it, it never calculates it.

-- Null: the paper is older than this table, or a starting position: it has no list, and the page says so.
alter table sub_attachment add column proofs_at timestamptz;
alter table mkt_decompte add column proofs_at timestamptz;

create table paper_proof (
  id                uuid primary key default gen_random_uuid(),
  org_id            uuid not null references organization(id),
  project_id        uuid not null references project(id),
  attachment_id     uuid references sub_attachment(id),
  decompte_id       uuid references mkt_decompte(id),
  contract_line_id  uuid references sub_contract_line(id),
  article_key       text not null,
  entry_id          uuid not null references site_entry(id),
  quantity          numeric(18,4) not null,
  taken_back        boolean not null default false,
  created_at        timestamptz not null default now(),
  released_at       timestamptz,
  constraint ck_paper_proof_one_paper check (num_nonnulls(attachment_id, decompte_id) = 1),
  constraint ck_paper_proof_line check ((attachment_id is null) = (contract_line_id is null)),
  constraint ck_paper_proof_sign check (case when taken_back then quantity <= 0 else quantity >= 0 end)
);
comment on table paper_proof is 'The accepted entries behind a validated attachement or an issued décompte, fixed that day. taken_back: an entry of an earlier paper was corrected, and this paper takes its quantity back. released_at: the décompte was taken back into draft.';
comment on column sub_attachment.proofs_at is 'When the list of its site entries was fixed. Null: it has none.';
comment on column mkt_decompte.proofs_at is 'When the list of its site entries was fixed. Null: it has none.';
-- One metre is in one paper of the subcontractor, and in one bill of the client.
create unique index uq_paper_proof_sub on paper_proof (entry_id, taken_back) where attachment_id is not null and released_at is null;
create unique index uq_paper_proof_client on paper_proof (entry_id, taken_back) where decompte_id is not null and released_at is null;
create index ix_paper_proof_org on paper_proof (org_id, project_id);
create index ix_paper_proof_attachment on paper_proof (attachment_id) where attachment_id is not null;
create index ix_paper_proof_decompte on paper_proof (decompte_id) where decompte_id is not null;
create index ix_paper_proof_line on paper_proof (contract_line_id) where contract_line_id is not null;

-- Written just before the paper is frozen, never after. A row only learns that its bill was taken back.
create or replace function hydra_paper_proof_guard() returns trigger language plpgsql as $$
begin
  if tg_op = 'INSERT' then
    if exists (select 1 from sub_attachment a where a.id = new.attachment_id and a.status <> 'DRAFT')
       or exists (select 1 from mkt_decompte d where d.id = new.decompte_id and (d.status <> 'DRAFT' or d.archived_at is not null)) then
      raise exception 'HYDRA:PAPER_PROOF_LOCKED:Les preuves d''un papier validé ne changent plus : l''écart se corrige dans le papier suivant.';
    end if;
    return new;
  end if;
  if tg_op = 'UPDATE' and old.released_at is null and new.released_at is not null and old.decompte_id is not null
     and (to_jsonb(new) - 'released_at') = (to_jsonb(old) - 'released_at')
     and exists (select 1 from mkt_decompte d where d.id = old.decompte_id and d.cancel_reason is not null) then
    return new;
  end if;
  raise exception 'HYDRA:PAPER_PROOF_LOCKED:Les preuves d''un papier validé ne changent plus : l''écart se corrige dans le papier suivant.';
end $$;
create trigger trg_paper_proof_guard before insert or update or delete on paper_proof for each row execute function hydra_paper_proof_guard();

alter table paper_proof enable row level security;
alter table paper_proof force row level security;
create policy tenant_isolation on paper_proof for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, update on paper_proof to hydra_app;
select hydra_enable_history('paper_proof');
