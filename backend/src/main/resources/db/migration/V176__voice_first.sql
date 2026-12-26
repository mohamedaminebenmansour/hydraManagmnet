-- V176 — T197 (docs/modules/field/sons-gardes.md, D304): a voice still needed is never deleted, and a sound that cannot move stops trying each minute.
--   1. answer_voice keeps its line after a deletion, so that a page says « Son supprimé »; a function says which ones the delay may delete;
--   2. site_message_part: how many times the move to a file failed, and when to try again;
--   3. voice_setting: when the gérant read that sounds cannot move.

alter table answer_voice
  alter column content drop not null,
  add column erased_at timestamptz,
  add constraint ck_answer_voice_place check (num_nonnulls(content, erased_at) = 1);
comment on column answer_voice.erased_at is 'Deleted by the delay of the company (SK2, SK3). The line stays: the page says « Son supprimé ».';
comment on table answer_voice is 'The voice of a refusal, of a request of the site or of a « Un souci ? »: its id is the id of that thing. In the database: a few per week, under 500 KB.';
revoke delete on answer_voice from hydra_app;
grant update (content, erased_at) on answer_voice to hydra_app;

create function hydra_answer_voice_guard() returns trigger language plpgsql as $$
begin
  if new.id <> old.id or new.org_id <> old.org_id or new.content_type <> old.content_type or new.content is not null and new.content is distinct from old.content
     or old.erased_at is not null and new.erased_at is distinct from old.erased_at then
    raise exception 'HYDRA:SOUND_FIXED:Un son gardé ne change pas, et un son supprimé ne revient pas.';
  end if;
  return new;
end $$;
create trigger answer_voice_guard before update on answer_voice for each row execute function hydra_answer_voice_guard();

-- The other voices that the delay may delete today (SK3): the delay counts from the end of the thing, never from the day of the voice, and what is open or contested is kept.
-- A voice whose thing is not one of these four is never deleted: a new use of answer_voice must first say here when it ends.
create function hydra_old_answers(p_org uuid, p_months integer) returns table (voice_id uuid, entity text) language sql stable as $$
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
$$;

alter table site_message_part
  add column move_tries integer not null default 0 check (move_tries >= 0),
  add column move_next  timestamptz,
  add column stuck_at   timestamptz;
comment on column site_message_part.move_tries is 'How many times the sound could not go to a file (SK5). It stays in the database and is played from there. After 3: once a day, and the gérant is told.';
comment on column site_message_part.stuck_at is 'The third failure. Empty when it moved.';
grant update (move_tries, move_next, stuck_at) on site_message_part to hydra_app;

alter table voice_setting add column stuck_seen_at timestamptz;
comment on column voice_setting.stuck_seen_at is 'When the gérant read that sounds cannot move: one breakdown is said once.';
