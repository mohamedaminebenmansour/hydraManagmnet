-- V146 — T146 (docs/modules/user/connexion-telephone.md, TP11): the office is told when a phone of the site gives no more news.
-- Without a row in mobile_setting: 2 working days.
alter table mobile_setting add column silent_days int default 2 check (silent_days between 1 and 15);
comment on column mobile_setting.silent_days is 'Working days without contact before the office is told. Null: never.';
