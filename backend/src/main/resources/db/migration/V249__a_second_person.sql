-- V249 — T442 (docs/modules/platform/controles.md CT11, docs/modules/subcontract/au-dessus-du-contrat.md): work far above the contract waits for a second person.
-- The paper stays a draft while it waits: every page that counts reads the validated ones only, so nothing is « à payer » before the second yes.

alter table control_rule drop constraint control_rule_mode_check;
alter table control_rule add constraint control_rule_mode_check check (mode in ('OFF', 'WARN', 'REASON', 'SECOND', 'BLOCK'));
alter table control_pass drop constraint control_pass_mode_check;
alter table control_pass add constraint control_pass_mode_check check (mode in ('WARN', 'REASON', 'SECOND'));

alter table sub_attachment
  add column over_asked_by uuid references app_user(id),
  add column over_asked_at timestamptz,
  add column over_reason   text check (length(over_reason) between 3 and 500),
  add constraint ck_sub_attachment_over check ((over_asked_by is null) = (over_asked_at is null) and (over_asked_by is null) = (over_reason is null));
create index ix_sub_attachment_over_asked_by on sub_attachment (over_asked_by);
comment on column sub_attachment.over_asked_by is 'T442: who validated above the contract and may not confirm alone. Another person, or the gérant, makes it count.';
