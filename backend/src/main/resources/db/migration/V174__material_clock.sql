-- T178 (docs/modules/subcontract/horloge-du-materiel.md, D302): days added because we brought a thing late, with the request they come from.
-- idle_people: people of the subcontractor stopped on these days, one day of one person each, as the sheets said at the decision. Never an amount (MC9).
alter table sub_day_added add column request_id uuid references site_request (id),
  add column idle_people numeric(10,1) check (idle_people >= 0),
  add constraint chk_sub_day_added_request check (request_id is null or cause = 'OUR_LATE');
-- One decision for one request, also when two people press at the same second (MC7).
create unique index uq_sub_day_added_request on sub_day_added (request_id) where request_id is not null;
create index if not exists ix_site_request_party on site_request (party_id, project_id) where party_id is not null;
