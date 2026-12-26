-- T207 (D312, docs/modules/platform/mise-en-route.md ME-9): the menu starts simple; a person asks for every page as tabs. One more thing a person says: MENU_ALL.
alter table company_start_mark drop constraint if exists company_start_mark_item_check;
alter table company_start_mark add constraint company_start_mark_item_check
  check (item in ('RATES', 'MONEY', 'SITE', 'CONTRACTS', 'SUPPLIERS', 'PAGE', 'MENU_ALL'));
