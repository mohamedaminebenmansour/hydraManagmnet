-- V235 — T411 (docs/modules/organization/modules.md MO1 to MO8, MOD-04): a company switches off what it does not use. No row = on, so nothing changes for a company that says nothing.
-- Off takes the rights of the module away from everybody in the company, the gérant too, and its work out of « À faire ». No data is touched.
create table org_module (
  org_id     uuid not null references organization(id),
  module     text not null,
  enabled    boolean not null,
  changed_by uuid not null references app_user(id),
  changed_at timestamptz not null default now(),
  primary key (org_id, module)
);
alter table org_module enable row level security;
alter table org_module force row level security;
create policy tenant_isolation on org_module for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert, update on org_module to hydra_app;
select hydra_enable_history('org_module');

-- What belongs to each module, the same for every company. RIGHT: a permission; ACTION: a kind of line of « À faire ». CONTROL: a check that asks for something of this module; it may need two. A test refuses a permission that nobody placed (ModuleTest).
create table module_part (
  module text not null,
  kind   text not null check (kind in ('RIGHT', 'ACTION', 'CONTROL')),
  code   text not null,
  primary key (kind, code, module)
);
create unique index ux_module_part_one on module_part (kind, code) where kind <> 'CONTROL';
comment on table module_part is 'T411: the rights and the kinds of actions of each module that a company may switch off. What is not here belongs to the base and is always on.';
grant select on module_part to hydra_app;
insert into module_part (module, kind, code)
select m, k, c from (values
  ('SITE', 'RIGHT', array['FIELD_CREATE', 'FIELD_CHECK', 'PAPER_SEND', 'SITE_DAY_READ', 'VOICE_LISTEN']),
  ('SITE', 'ACTION', array['SITE_ENTRY', 'SITE_REQUEST', 'SITE_NEED', 'NEED_WHY', 'VOICE', 'VOICE_REPLY']),
  ('TICKET', 'RIGHT', array['TICKET_READ', 'TICKET_WRITE', 'TICKET_ASSIGN']),
  ('TICKET', 'ACTION', array['TICKET', 'PROBLEM']),
  ('MACHINE', 'RIGHT', array['MACHINE_READ', 'MACHINE_REPAIR']),
  ('QUALITY', 'RIGHT', array['QUALITY_WRITE', 'TEST_NOTE']),
  ('LETTER', 'RIGHT', array['LETTER_READ', 'LETTER_WRITE']),
  ('MARKET', 'RIGHT', array['MARKET_READ', 'MARKET_WRITE', 'MARKET_ISSUE', 'STOP_DECLARE', 'EXTRA_WRITE']),
  ('MARKET', 'ACTION', array['BILL_ISSUE', 'BILL_FILE']),
  ('SUBCONTRACT', 'RIGHT', array['SUBCONTRACT_READ', 'SUBCONTRACT_WRITE', 'SUBCONTRACT_VALIDATE']),
  ('SUBCONTRACT', 'ACTION', array['SUB_ATTACHMENT']),
  ('PURCHASE', 'RIGHT', array['PURCHASE_READ', 'PURCHASE_WRITE', 'INVOICE_READ', 'INVOICE_WRITE']),
  ('PURCHASE', 'ACTION', array['PURCHASE_ORDER', 'ORDER_TO_FIX']),
  ('STOCK', 'RIGHT', array['STOCK_VIEW', 'STOCK_MOVE', 'STOCK_ADMIN', 'STOCK_CONFIRM', 'ITEM_WRITE']),
  ('CASH', 'RIGHT', array['CASH_READ', 'CASH_DRAFT', 'CASH_SUBMIT', 'CASH_POST', 'CASH_VOID', 'CASH_POT_MANAGE', 'CASH_GAP_DECIDE', 'BANK_READ', 'BANK_RECONCILE', 'RIB_APPROVE', 'PERIOD_CLOSE', 'PERIOD_REOPEN']),
  ('CASH', 'ACTION', array['CASH_MOVEMENT', 'CASH_TRANSIT', 'CASH_COUNT', 'CASH_SIGN', 'CASH_GAP', 'CASH_TO_FIX', 'BANK_LINE', 'BANK_REVIEW', 'BANK_APPROVAL', 'MONEY_CHECK', 'MONEY_REQUEST', 'PARTY_RIB']),
  ('COST', 'RIGHT', array['COST_READ', 'COST_ASSIGN']),
  ('CONTROLE', 'RIGHT', array['CTL_READ', 'CTL_JUSTIFY', 'CTL_IMPORT']),
  ('SITE', 'CONTROL', array['BILL_ABOVE_SITE', 'SUB_ABOVE_SITE', 'MACHINE_HOURS', 'MONTH_MESSAGE']),
  ('QUALITY', 'CONTROL', array['TEST_MISSING']),
  ('MACHINE', 'CONTROL', array['MACHINE_HOURS', 'MACHINE_NOT_NAMED', 'FUEL_GAP']),
  ('MARKET', 'CONTROL', array['SUB_BEFORE_CLIENT']),
  ('SUBCONTRACT', 'CONTROL', array['SUB_PAPERS_DUE', 'SUB_BEFORE_CLIENT', 'SUB_NO_INVOICE', 'SUB_GUARANTEE', 'SUB_WORKERS_PAID', 'SUB_CONTESTED', 'SUB_NOT_ANSWERED', 'SUB_MATERIAL_LEFT', 'MONTH_ATTACHMENT']),
  ('PURCHASE', 'CONTROL', array['SUB_NO_INVOICE', 'MONTH_DELIVERY', 'DELIVERY_INVOICED']),
  ('STOCK', 'CONTROL', array['SUB_MATERIAL_LEFT', 'MONTH_DELIVERY', 'DELIVERY_TO_CONFIRM', 'FUEL_GAP']),
  ('CONTROLE', 'CONTROL', array['MONTH_EXCEL'])) as x(m, k, codes) cross join lateral unnest(codes) as c;

-- The rights that are off, beside the company: the two questions below are asked for each line of a long list, so they must find the answer on one row.
alter table organization add column off_rights text[] not null default '{}';
comment on column organization.off_rights is 'T411: written by a trigger from org_module and module_part, never by hand.';

create function hydra_off_rights_follow() returns trigger language plpgsql as $$
begin
  update organization set off_rights = coalesce((select array_agg(m.code order by m.code) from org_module o join module_part m on m.module = o.module and m.kind = 'RIGHT'
                                                  where o.org_id = new.org_id and not o.enabled), '{}') where id = new.org_id;
  return null;
end $$;
create trigger off_rights_follow after insert or update on org_module for each row execute function hydra_off_rights_follow();

-- The two questions « may this person? », as V167 left them (plpgsql, planned once: in plain SQL they are planned again at each call and every list is ten times slower), with the module asked last.
create or replace function hydra_has_permission(p_user uuid, p_perm text) returns boolean language plpgsql stable cost 1000 as $$ begin return (
  select (exists (select 1 from app_user u where u.id = p_user and u.is_owner)
      or exists (select 1 from user_role ur join role_permission rp on rp.role_id = ur.role_id and rp.permission_id = p_perm
                  where ur.user_id = p_user))
     and not exists (select 1 from organization o where o.id = hydra_current_org() and p_perm = any (o.off_rights))); end $$;

create or replace function hydra_sees_project(p_project uuid, p_user uuid, p_perm text) returns boolean language plpgsql stable cost 1000 as $$ begin return (
  select p_project is not null and p_user is not null and (
       exists (select 1 from app_user u where u.id = p_user and u.is_owner)
    or exists (select 1
                 from user_role ur
                 join role r on r.id = ur.role_id and r.scope_type = 'ALL'
                 join role_permission rp on rp.role_id = r.id and rp.permission_id = p_perm
                where ur.user_id = p_user)
    or exists (select 1 from project_member pm where pm.project_id = p_project and pm.user_id = p_user))
    and not exists (select 1 from organization o where o.id = hydra_current_org() and p_perm = any (o.off_rights))); end $$;
