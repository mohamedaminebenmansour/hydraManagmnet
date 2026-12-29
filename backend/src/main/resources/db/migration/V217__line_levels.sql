-- T361 (docs/modules/place/lignes.md LI12 to LI14): the levels of the plan, pasted with the points. All optional: a line without levels works as before.
alter table lin_point
  add column ground_level numeric(8,3) check (ground_level between -500 and 9000),     -- TN, natural ground, in metres
  add column pipe_level   numeric(8,3) check (pipe_level between -500 and 9000),       -- « fil d'eau », in metres
  add column depth        numeric(6,3) check (depth between -50 and 50),               -- as written on the plan; ground - pipe when both are known
  add column diameter_mm  numeric(6,1) check (diameter_mm between 10 and 5000);        -- as written on the plan
comment on column lin_point.depth is 'As written on the plan. Never invented: null when the plan does not say it.';
