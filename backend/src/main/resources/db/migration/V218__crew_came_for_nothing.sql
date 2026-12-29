-- T364 (docs/modules/field/pointage.md PT-4b): somebody named came and did not work (rain, breakdown, waiting): present, zero hours, and the reason.
-- Until now zero hours was « absent », so a rain day could not be written for our own people.
alter table site_day_worker add column idle_reason text check (idle_reason in ('BREAKDOWN', 'WAITING', 'RAIN'));
comment on column site_day_worker.idle_reason is 'Why a person who was there did not work. Same words as site_day_line.idle_reason.';
alter table site_day_worker drop constraint chk_site_day_worker_hours;
alter table site_day_worker add constraint chk_site_day_worker_hours
  check (case when mark = 'ABSENT' then hours = 0 and idle_reason is null else hours > 0 or idle_reason is not null end);
