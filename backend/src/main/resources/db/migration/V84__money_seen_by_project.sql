-- T28: « does this person see all the money? » is asked per chantier, not per operation. This index answers
-- « has this chantier any money movement? » without reading the movements of the company.
create index if not exists ix_cash_movement_org_project on cash_movement (org_id, project_id) where project_id is not null;
