-- V93 — T37 / A8, deliveries without a price (docs/modules/purchase/a-valoriser.md, D171).
-- The price a person writes on a line delivered without an ordered price, until the invoice comes. It changes no stock,
-- no debt and no cost: it only says how much is still to come. 0 = free of charge.
alter table bon_livraison_line
  add column if not exists unit_price numeric(18,3) check (unit_price is null or unit_price >= 0),
  add column if not exists priced_by  uuid references app_user(id),
  add column if not exists priced_at  timestamptz;
comment on column bon_livraison_line.unit_price is 'Price written by a person on a delivery without an ordered price (T37 A8). Never copied from an order or an invoice.';
