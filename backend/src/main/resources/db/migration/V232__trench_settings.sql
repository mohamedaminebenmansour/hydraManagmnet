-- V232 — T378 (docs/modules/line/quantites.md): how a trench is counted. One row for the company, one for each contract with the client and each subcontract: a copy, made when the contract is made.
-- A change of the company never touches a contract that exists.
create table lin_trench_setting (
  id          uuid primary key default gen_random_uuid(),
  org_id      uuid not null references organization(id),
  market_id   uuid references mkt_market(id) on delete cascade,
  contract_id uuid references sub_contract(id) on delete cascade,
  width_min   numeric(5,2) not null default 0.60 check (width_min between 0.20 and 10),
  side_space  numeric(5,2) not null default 0.20 check (side_space between 0 and 5),
  bed         numeric(5,2) not null default 0.10 check (bed between 0 and 1),
  bed_where   text not null default 'ALL' check (bed_where in ('ALL', 'ROCK')),
  cover       numeric(5,2) not null default 0.10 check (cover between 0 and 2),
  sand_where  text not null default 'ROCK' check (sand_where in ('ROCK', 'ALL', 'SAID')),
  slope       numeric(5,2) not null default 0 check (slope between 0 and 3),
  swelling    numeric(5,2) not null default 1.30 check (swelling between 1 and 3),
  dig_unit    text check (dig_unit in ('M', 'M3')),
  rock_unit   text check (rock_unit in ('M', 'M3')),
  sand_unit   text check (sand_unit in ('M', 'M3')),
  fill_unit   text check (fill_unit in ('M', 'M3')),
  updated_by  uuid references app_user(id),
  updated_at  timestamptz not null default now(),
  check (num_nonnulls(market_id, contract_id) <= 1)
);
comment on table lin_trench_setting is 'T378: sizes in metres. No market and no contract: the company, copied to each new contract.';
comment on column lin_trench_setting.side_space is 'Working space on each side of the pipe: the width is the largest of width_min and the pipe + 2 × side_space.';
comment on column lin_trench_setting.slope is 'Opening of each side for one metre of depth. 0: straight sides.';
comment on column lin_trench_setting.sand_where is 'ROCK: in rock, and where the site said that sand was put. ALL: everywhere. SAID: only where the site said it.';
comment on column lin_trench_setting.dig_unit is 'M or M3; null: the unit of the article.';
comment on column lin_trench_setting.updated_by is 'Null: the copy made with the contract, nobody changed it.';
create unique index uq_lin_trench_setting on lin_trench_setting (org_id, coalesce(market_id, contract_id, '00000000-0000-0000-0000-000000000000'));
create index ix_lin_trench_setting_market_id on lin_trench_setting (market_id);
create index ix_lin_trench_setting_contract_id on lin_trench_setting (contract_id);
create index ix_lin_trench_setting_updated_by on lin_trench_setting (updated_by);
alter table lin_trench_setting enable row level security;
alter table lin_trench_setting force row level security;
create policy tenant_isolation on lin_trench_setting for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, update on lin_trench_setting to hydra_app;
select hydra_enable_history('lin_trench_setting');

-- The copy. Without a row of the company: the values above.
create function hydra_trench_copy(p_org uuid, p_market uuid, p_contract uuid) returns void language sql as $$
  with own as (
    insert into lin_trench_setting (org_id, market_id, contract_id, width_min, side_space, bed, bed_where, cover, sand_where, slope, swelling, dig_unit, rock_unit, sand_unit, fill_unit)
    select org_id, p_market, p_contract, width_min, side_space, bed, bed_where, cover, sand_where, slope, swelling, dig_unit, rock_unit, sand_unit, fill_unit
      from lin_trench_setting where org_id = p_org and market_id is null and contract_id is null on conflict do nothing returning 1)
  insert into lin_trench_setting (org_id, market_id, contract_id) select p_org, p_market, p_contract
   where not exists (select 1 from lin_trench_setting where org_id = p_org and market_id is null and contract_id is null) on conflict do nothing
$$;
create function hydra_trench_of_contract() returns trigger language plpgsql as $$
begin
  if tg_table_name = 'mkt_market' then perform hydra_trench_copy(new.org_id, new.id, null); else perform hydra_trench_copy(new.org_id, null, new.id); end if;
  return new;
end $$;
create trigger trench_setting after insert on mkt_market for each row execute function hydra_trench_of_contract();
create trigger trench_setting after insert on sub_contract for each row execute function hydra_trench_of_contract();
insert into lin_trench_setting (org_id, market_id) select org_id, id from mkt_market;
insert into lin_trench_setting (org_id, contract_id) select org_id, id from sub_contract;
