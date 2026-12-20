-- V85 — T30 (docs/modules/cash/tableaux-de-bord.md TB8, D161): a new money alert, « Chantier : payé plus qu'encaissé » (doc 50 A12).
-- Like every money alert it is calculated (tn.hydra.cash.alert); only the limit chosen by the company is stored.
alter table money_alert_setting drop constraint if exists money_alert_setting_code_check;
alter table money_alert_setting add constraint money_alert_setting_code_check
  check (code in ('GAP', 'NEGATIVE', 'LOW', 'STATEMENT', 'UNSEEN', 'NOT_COUNTED', 'NO_PAPER', 'ADVANCE', 'SITE_CASH', 'CASH_LIMIT'));
