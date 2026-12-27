-- V186 — T236 (docs/modules/market/fin-de-chantier.md, D316): the end of a chantier. Two facts that a person says; everything else is read where it is already written.
-- They change no figure of a bill, so they stay open after the first décompte (hydra_mkt_guard does not list them), like V110.
alter table mkt_market add column provisional_acceptance_on date;
alter table mkt_market add column warranty_months smallint check (warranty_months between 0 and 120);
comment on column mkt_market.provisional_acceptance_on is 'Réception provisoire, as written on its report.';
comment on column mkt_market.warranty_months is 'Delay of the contract between the two acceptances, in months. Asked, never a rule of HYDRA.';
