-- V194 — T276, T277, T259 (docs/modules/place/pieces.md, voix-carte.md, hors-ligne.md, D341 to D344): a problem or a difficult place on a piece of a structure, a voice left on the map, and what the phone says without network.

-- T277: a problem is on a line, or on a piece, or on the whole chantier. Never on two things.
alter table plc_problem add column piece_id uuid references pce_piece(id);
alter table plc_problem add constraint ck_plc_problem_one_place check (num_nonnulls(line_id, piece_id) <= 1);
create index ix_plc_problem_piece on plc_problem (piece_id) where piece_id is not null;

alter table lin_special add column piece_id uuid references pce_piece(id);
alter table lin_special alter column line_id drop not null;
alter table lin_special alter column from_pk drop not null;
alter table lin_special alter column to_pk drop not null;
alter table lin_special add constraint ck_lin_special_place check (num_nonnulls(line_id, from_pk, to_pk) = 3 and piece_id is null or num_nonnulls(line_id, from_pk, to_pk) = 0 and piece_id is not null);
create index ix_lin_special_piece on lin_special (piece_id) where piece_id is not null;
comment on table lin_special is 'A difficult place of a line or of a piece, planned: road, river, rock, water. HYDRA warns before the work arrives.';

-- T259: a step said on the phone has the photo of its entry, which arrives later.
alter table pce_step add column entry_id uuid references site_entry(id);
create index ix_pce_step_entry on pce_step (entry_id) where entry_id is not null;
comment on column pce_step.entry_id is 'The entry of the phone that said it: its photo is the photo of the step.';

-- T276: who listened to the voice of a « signalement ». The sound itself is in answer_voice, with the id of the ticket.
create table ticket_heard (
  ticket_id  uuid not null references ticket(id) on delete cascade,
  user_id    uuid not null references app_user(id),
  org_id     uuid not null references organization(id),
  heard_at   timestamptz not null default now(),
  primary key (ticket_id, user_id)
);
comment on table ticket_heard is 'A person played the voice of this ticket. Said by the page or by the phone, never deduced from a download.';
create index ix_ticket_heard_org on ticket_heard (org_id);
create index ix_ticket_heard_user on ticket_heard (user_id);
alter table ticket_heard enable row level security;
alter table ticket_heard force row level security;
create policy tenant_isolation on ticket_heard for all using (org_id = (select hydra_current_org())) with check (org_id = (select hydra_current_org()));
grant select, insert on ticket_heard to hydra_app;
select hydra_enable_history('ticket_heard', 'ticket_id');

-- The function of V176 and one source more: the voice of a ticket that is finished follows the same delay (SK2).
create or replace function hydra_old_answers(p_org uuid, p_months integer) returns table (voice_id uuid, entity text) language sql stable as $$
  with recursive limit_day as (select now() - make_interval(months => p_months) as at),
  kept as (select id from answer_voice where org_id = p_org and erased_at is null),
  -- A refused entry and what was sent again after it: the talk goes on until its last entry is accepted, or was « déjà envoyé ».
  talk as (
    select e.id as root, e.id, e.status, e.refuse_code from site_entry e join kept k on k.id = e.id where e.status = 'REFUSED'
    union
    select t.root, c.id, c.status, c.refuse_code from talk t join site_entry c on c.corrects_id = t.id
  )
  select t.id, 'trouble' from trouble t join kept k on k.id = t.id cross join limit_day l where t.done_at < l.at
  union all
  select e.id, 'site_entry' from site_entry e join kept k on k.id = e.id cross join limit_day l
   where e.status = 'REFUSED' and e.decided_at < l.at
     and not exists (select 1 from talk t where t.root = e.id and (t.status = 'PENDING' or t.status = 'REFUSED' and t.refuse_code is distinct from 'ALREADY_SENT')
                        and not exists (select 1 from site_entry c where c.corrects_id = t.id))
  union all
  select m.id, 'money_request' from money_request m join kept k on k.id = m.id cross join limit_day l where m.status = 'REFUSED' and m.decided_at < l.at
  union all
  select r.id, 'site_request' from site_request_now r join kept k on k.id = r.id cross join limit_day l
   where r.state not in ('DECIDE', 'SERVE') and (r.explain_before is null or r.explained_at is not null)
     and greatest(r.created_at, r.accepted_at, r.ended_at, r.explained_at, (select max(a.created_at) from site_request_act a where a.request_id = r.id)) < l.at
     and not exists (select 1 from sub_dispute d join sub_contract s on s.id = d.contract_id where d.org_id = r.org_id and d.status = 'OPEN' and s.project_id = r.project_id and s.party_id = r.party_id)
  union all
  select t.id, 'ticket' from ticket t join kept k on k.id = t.id cross join limit_day l where t.status in ('RESOLVED', 'CLOSED', 'CANCELLED') and coalesce(t.closed_at, t.resolved_at, t.updated_at) < l.at
$$;
