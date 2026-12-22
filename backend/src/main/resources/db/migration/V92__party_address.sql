-- V92 — T35 S1 (docs/modules/sales/spec.md IF7, D170): what an invoice must say about the client.
-- The third party had a name, a tax id and a phone, no address. Optional here: only issuing an invoice will ask for it.
alter table party
  add column if not exists address text check (address is null or length(address) <= 250),
  add column if not exists city    text check (city is null or length(city) <= 80),
  add column if not exists rne     text check (rne is null or length(rne) <= 40);
comment on column party.address is 'Street and number, printed on the invoices issued to this client (T35).';
comment on column party.rne is 'Company register number (RNE, formerly RC). Same name as company_profile.rne.';
