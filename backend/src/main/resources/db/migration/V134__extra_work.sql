-- V134 — T122 (docs/modules/market/travaux-en-plus.md, D251): the work that is not in the contract, written down the same day, then asked to the client.
-- It writes no money: the request to the client is a claim (V124), with the kind EXTRA_WORK.

-- 1. The causes, a list of the company; the rules of the company ------------------------------------------------------------
alter table company_list_item drop constraint company_list_item_list_check;
alter table company_list_item add constraint company_list_item_list_check check (list in ('TEST', 'CLAUSE', 'LOSS_CAUSE', 'EXTRA_CAUSE'));

create table extra_work_setting (
  org_id      uuid primary key references organization(id),
  ask_days    int not null default 7 check (ask_days between 0 and 365),
  need_photo  boolean not null default true,
  updated_by  uuid references app_user(id),
  updated_at  timestamptz not null default now()
);
comment on column extra_work_setting.ask_days is 'Days between the work and the request to the client. After, the line is late.';

-- 2. A new kind of claim ----------------------------------------------------------------------------------------------------
alter table mkt_claim drop constraint mkt_claim_kind_check;
alter table mkt_claim add constraint mkt_claim_kind_check check (kind in ('ADVANCE', 'PRICE_UPDATE', 'LATE_INTEREST', 'INDEMNITY', 'EXTRA_WORK'));

-- 3. The work ---------------------------------------------------------------------------------------------------------------
create table extra_work (
  id            uuid primary key,
  org_id        uuid not null references organization(id),
  project_id    uuid not null references project(id),
  day           date not null,
  cause_id      uuid not null references company_list_item(id),
  what          text not null check (length(trim(what)) between 3 and 300),
  place         text check (length(place) <= 120),
  article_id    uuid references project_article(id),
  quantity      numeric(18,3) not null check (quantity > 0),
  unit          text not null check (length(trim(unit)) between 1 and 20),
  asked_by      text check (length(trim(asked_by)) between 2 and 80),
  order_ref     text check (length(trim(order_ref)) between 1 and 80),
  party_id      uuid references party(id),
  note          text check (length(note) <= 500),
  price         numeric(18,3) check (price > 0),
  drop_reason   text check (length(trim(drop_reason)) between 3 and 300),
  claim_id      uuid references mkt_claim(id),
  cancelled_at  timestamptz,
  cancel_reason text check (length(trim(cancel_reason)) between 3 and 300),
  version       int not null default 0,
  created_by    uuid not null references app_user(id),
  created_at    timestamptz not null default now(),
  updated_by    uuid references app_user(id),
  updated_at    timestamptz,
  constraint chk_extra_cancel check ((cancelled_at is null) = (cancel_reason is null)),
  constraint chk_extra_one_end check (num_nonnulls(drop_reason, claim_id, cancelled_at) <= 1)
);
create index ix_extra_work_list on extra_work (org_id, project_id, day desc);
create index ix_extra_work_claim on extra_work (claim_id) where claim_id is not null;
create index ix_extra_work_article on extra_work (org_id, article_id) where article_id is not null;
create index ix_extra_work_cause on extra_work (cause_id);
create index ix_extra_work_party on extra_work (party_id) where party_id is not null;
comment on column extra_work.article_id is 'The article of the bordereau that has the price of this work. Empty = work that is not in the bordereau: a person gives the price.';
comment on column extra_work.order_ref is 'The written order of the client (PV, ordre de service, e-mail). Empty = only said.';
comment on column extra_work.price is 'Price of one unit without tax. Empty = the price of the article. Written for good when the client is asked.';

create table extra_work_file (
  document_id uuid primary key references document(id),
  extra_id    uuid not null references extra_work(id),
  org_id      uuid not null references organization(id),
  created_by  uuid not null references app_user(id),
  created_at  timestamptz not null default now()
);
create index ix_extra_work_file on extra_work_file (org_id, extra_id);
create index ix_extra_work_file_extra on extra_work_file (extra_id);

do $$
declare t text;
begin
  foreach t in array array['extra_work_setting', 'extra_work', 'extra_work_file'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
    execute format('grant select, insert, update on %I to hydra_app', t);
    execute format('revoke delete on %I from hydra_app', t);
  end loop;
end $$;
select hydra_enable_history('extra_work_setting');
select hydra_enable_history('extra_work');
select hydra_enable_history('extra_work_file', 'extra_id');

-- 4. The right of the site. It shows no amount ------------------------------------------------------------------------------
insert into permission (id, description) values ('EXTRA_WRITE', 'Noter un travail en plus et joindre sa photo') on conflict (id) do nothing;
insert into role_permission (role_id, permission_id)
select r.id, 'EXTRA_WRITE' from role r
 where r.code in ('OWNER', 'CHEF_PROJET', 'CONDUCTEUR', 'CHEF_CHANTIER', 'INGENIEUR', 'METREUR') and (r.org_id is null or r.code = 'OWNER')
on conflict (role_id, permission_id) do nothing;

-- 5. The letter, for the companies that already opened their models (the others receive it with the first ones) --------------
insert into let_model (org_id, code, label, subject, body, answer_days, sort_order)
select m.org_id, 'EXTRA_WORK', 'Demande de travaux supplémentaires', 'Travaux supplémentaires, marché {marché}',
       E'Madame, Monsieur,\n\nDans le cadre du marché {marché}, projet « {chantier} », nous avons exécuté des travaux qui ne sont pas prévus au marché :\n\n{détail}\n\nMontant total hors taxes : {montant} TND.\n\n'
       'Nous vous demandons de confirmer ces travaux et de les régulariser par un ordre de service ou un avenant. Les photos et les ordres reçus sont joints à la présente.\n\n'
       'Veuillez agréer, Madame, Monsieur, l''expression de nos salutations distinguées.', 15, max(m.sort_order) + 1
  from let_model m group by m.org_id
on conflict do nothing;
