-- T179 (D308, docs/modules/subcontract/modele-de-contrat.md): the texts of the contracts of the company, in French and in Arabic, and the text each contract was made with.
create table sub_model (
  id         uuid primary key default gen_random_uuid(),
  org_id     uuid not null references organization (id),
  code       text check (length(code) <= 40),
  label      text not null check (length(btrim(label)) between 2 and 80),
  active     boolean not null default true,
  created_by uuid references app_user (id),
  created_at timestamptz not null default now()
);
comment on column sub_model.code is 'A starting text of HYDRA; null: written by the company.';
create unique index uq_sub_model_code on sub_model (org_id, code) where code is not null;
create unique index uq_sub_model_label on sub_model (org_id, lower(btrim(label)));
create index ix_sub_model_by on sub_model (created_by) where created_by is not null;

-- CM1: a change is a new version. Only « our lawyer read it » may be added to a version, once.
create table sub_model_version (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization (id),
  model_id    uuid not null references sub_model (id),
  number      integer not null check (number > 0),
  title       text not null check (length(btrim(title)) between 2 and 200),
  body        text not null check (length(btrim(body)) between 2 and 40000),
  title_ar    text check (length(title_ar) <= 200),
  body_ar     text check (length(body_ar) <= 40000),
  lawyer_on   date,
  lawyer_by   uuid references app_user (id),
  created_by  uuid references app_user (id),
  created_at  timestamptz not null default now(),
  constraint uq_sub_model_version unique (model_id, number),
  constraint chk_sub_model_lawyer check ((lawyer_on is null) = (lawyer_by is null)),
  constraint chk_sub_model_arabic check ((title_ar is null) = (body_ar is null))
);
create index ix_sub_model_version_org on sub_model_version (org_id, model_id);
create index ix_sub_model_version_by on sub_model_version (created_by) where created_by is not null;
create index ix_sub_model_version_lawyer on sub_model_version (lawyer_by) where lawyer_by is not null;

create function hydra_sub_model_version_guard() returns trigger language plpgsql as $$
begin
  if tg_op = 'DELETE' or (to_jsonb(new) - 'lawyer_on' - 'lawyer_by') is distinct from (to_jsonb(old) - 'lawyer_on' - 'lawyer_by') or old.lawyer_on is not null then
    raise exception 'HYDRA:CONTRACT_MODEL_FROZEN:Une version de modèle ne change pas : enregistrez-en une nouvelle.';
  end if;
  return new;
end $$;
create trigger trg_sub_model_version_guard before update or delete on sub_model_version for each row execute function hydra_sub_model_version_guard();

-- CM2: the text of a contract, filled, word for word. The latest one counts; the older ones stay.
create table sub_contract_text (
  id          uuid primary key,
  org_id      uuid not null references organization (id),
  contract_id uuid not null references sub_contract (id),
  number      integer not null check (number > 0),
  version_id  uuid not null references sub_model_version (id),
  lang        text not null check (lang in ('FR', 'AR', 'BOTH')),
  counts      text not null check (counts in ('FR', 'AR')),
  title       text not null,
  body        text not null,
  title_ar    text,
  body_ar     text,
  extra       text check (length(extra) <= 4000),
  prices      jsonb not null,
  created_by  uuid not null references app_user (id),
  created_at  timestamptz not null default now(),
  constraint uq_sub_contract_text unique (contract_id, number),
  constraint chk_sub_text_arabic check (lang = 'FR' or (title_ar is not null and body_ar is not null)),
  constraint chk_sub_text_counts check (lang = 'BOTH' or counts = lang)
);
create index ix_sub_contract_text_org on sub_contract_text (org_id, contract_id);
create index ix_sub_contract_text_version on sub_contract_text (version_id);
create index ix_sub_contract_text_by on sub_contract_text (created_by);

create function hydra_sub_text_guard() returns trigger language plpgsql as $$
begin
  if tg_op <> 'INSERT' then raise exception 'HYDRA:CONTRACT_TEXT_FROZEN:Le texte d''un contrat ne change pas : faites-en un nouveau.'; end if;
  if exists (select 1 from sub_contract_check k where k.contract_id = new.contract_id and k.signed_at is not null) then
    raise exception 'HYDRA:CONTRACT_TEXT_SIGNED:Ce contrat est signé : son texte ne change plus. Un changement est un avenant.';
  end if;
  return new;
end $$;
create trigger trg_sub_text_guard before insert or update or delete on sub_contract_text for each row execute function hydra_sub_text_guard();

create table sub_text_setting (
  org_id     uuid primary key references organization (id),
  lang       text not null default 'FR' check (lang in ('FR', 'AR', 'BOTH')),
  counts     text not null default 'FR' check (counts in ('FR', 'AR')),
  updated_by uuid references app_user (id),
  updated_at timestamptz not null default now()
);
create index ix_sub_text_setting_by on sub_text_setting (updated_by) where updated_by is not null;

do $$
declare t text;
begin
  foreach t in array array['sub_model', 'sub_model_version', 'sub_contract_text', 'sub_text_setting'] loop
    execute format('alter table %I enable row level security', t);
    execute format('alter table %I force row level security', t);
    execute format('create policy tenant_isolation on %I for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()))', t);
  end loop;
end $$;
select hydra_enable_history('sub_model');
select hydra_enable_history('sub_model_version', 'model_id');
select hydra_enable_history('sub_contract_text', 'contract_id');
select hydra_enable_history('sub_text_setting');
