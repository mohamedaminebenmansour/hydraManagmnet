-- V220 — T371 (docs/modules/field/besoin.md BE-15, BE-16): « Il me faut » and « J'ai pris » from the phone write the request that already exists.
-- taken: the material has already left the store. Nobody decides any more: the storekeeper writes the exit (« Donner »), with all its rules. Until then the stock does not move.
-- files_expected: the photos and the voice come after the request, one by one. media_id: the id made by the phone, so that a photo sent twice is one.
alter table site_request add column taken boolean not null default false;
alter table site_request add column files_expected smallint not null default 0 check (files_expected between 0 and 6);
alter table site_request add constraint ck_site_request_taken check (not taken or kind = 'MATERIAL');
comment on column site_request.taken is 'T371: said by who took it. The stock moves only when the storekeeper writes the exit.';
alter table site_request_photo add column media_id uuid;
create unique index ux_site_request_photo_media on site_request_photo (media_id) where media_id is not null;
