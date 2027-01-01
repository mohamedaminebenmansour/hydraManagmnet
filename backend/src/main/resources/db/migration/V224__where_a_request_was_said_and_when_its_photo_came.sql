-- T392 (docs/modules/field/preuve-photo.md): « Il me faut » and « J'ai pris » keep where the phone was, like every other entry of the site.
-- No position, or a false one: accepted and marked. Nothing here blocks a request.
alter table site_request
  add column lat numeric(9,6) check (lat between -90 and 90),
  add column lng numeric(9,6) check (lng between -180 and 180),
  add column accuracy_m numeric(8,1) check (accuracy_m >= 0),
  add column position_at timestamptz,
  add column position_mocked boolean not null default false,
  add column clock_gap_seconds integer,
  add constraint ck_site_request_position check (num_nonnulls(lat, lng) in (0, 2));
comment on column site_request.position_mocked is 'The phone said that its position is simulated: kept and marked, never used to place something.';

-- When the photo reached HYDRA. The photos of before keep no hour: it is not invented.
alter table site_request_photo add column created_at timestamptz;
alter table site_request_photo alter column created_at set default now();
