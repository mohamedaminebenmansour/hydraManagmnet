-- T210 (docs/modules/field/le-chantier-recoit.md SR1): does the site read the name of who answered? Yes on the first day, as before this step.
alter table mobile_setting add column say_who boolean not null default true;
comment on column mobile_setting.say_who is 'false: the site reads « Le bureau », the office still reads the name.';
