-- V228 — T399, T400 (docs/modules/place/rocher.md RC8 to RC16): the rock is said by the site, measured by the office, then accepted or refused by the agent of the client.
-- No second table of metres: the row of lin_ground stays the only owner. A measured one answers a piece that was said (over_from, over_to) and takes its place; what was said is kept.
alter table lin_ground
  add column measured    boolean not null default false,
  add column over_from   numeric(12,2),
  add column over_to     numeric(12,2),
  add column accepted    boolean,
  add column agent       text,
  add column reason      text,
  add column paper_id    uuid references document(id),
  add column answered_by uuid references app_user(id),
  add column answered_at timestamptz,
  add constraint ck_lin_ground_over check ((over_from is null) = (over_to is null) and (over_from is null or measured)),
  add constraint ck_lin_ground_measured check (not measured or kind = 'ROCK'),
  add constraint ck_lin_ground_answered check ((accepted is null) = (answered_by is null) and (accepted is null) = (answered_at is null) and (accepted is null or (measured and agent is not null)) and (accepted is distinct from false or reason is not null));
comment on column lin_ground.accepted is 'T399: null = no answer yet; agent: who answered for the client, as written on the signed page; answered_by: who wrote it here.';
create index ix_lin_ground_paper on lin_ground (paper_id) where paper_id is not null;
grant update (accepted, agent, reason, paper_id, answered_by, answered_at) on lin_ground to hydra_app;
