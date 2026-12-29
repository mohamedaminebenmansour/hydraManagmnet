-- T346 (docs/modules/platform/mise-en-route.md ME-10): « Pas maintenant » to the morning e-mail is an answer too, asked once.
alter table company_start_mark drop constraint if exists company_start_mark_item_check;
alter table company_start_mark add constraint company_start_mark_item_check
  check (item in ('RATES', 'MONEY', 'SITE', 'CONTRACTS', 'SUPPLIERS', 'PAGE', 'MENU_ALL', 'MORNING'));
