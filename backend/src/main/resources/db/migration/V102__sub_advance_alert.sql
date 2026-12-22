-- V102 — T24d, first part (docs/modules/subcontract/spec.md ST10): a new money alert, « Avance d'un sous-traitant au-dessus du plafond ».
-- Like every money alert it is calculated (tn.hydra.cash.alert); only what the company chose (on or off, who follows it) is stored.
alter table money_alert_setting drop constraint if exists money_alert_setting_code_check;
alter table money_alert_setting add constraint money_alert_setting_code_check
  check (code in ('GAP', 'NEGATIVE', 'LOW', 'FORECAST_LOW', 'STATEMENT', 'UNSEEN', 'NOT_COUNTED', 'NO_PAPER', 'ADVANCE', 'SUB_ADVANCE', 'SITE_CASH', 'TAX_DUE', 'CASH_LIMIT'));
