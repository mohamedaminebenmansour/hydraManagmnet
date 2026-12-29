-- T341: a chantier has its store from the first day. Removing a chantier where nothing happened removes this empty store too.
-- A store with one movement still stops it: stock_movement keeps its own link to the place.
alter table stock_location drop constraint stock_location_project_id_fkey,
    add constraint stock_location_project_id_fkey foreign key (project_id) references project (id) on delete cascade;
