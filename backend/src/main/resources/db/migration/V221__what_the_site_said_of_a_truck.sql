-- T372 (docs/modules/field/arrivee.md AR1 to AR5): « C'est arrivé ». The site says which order it is and « tout est là », « il manque » or « abîmé ».
-- Both optional: an application of before, the office and a truck that no order explains write neither. Frozen like the rest of the entry.
alter table site_entry add column asked_order_id uuid references purchase_order(id);
alter table site_entry add column arrived text check (arrived in ('ALL', 'MISSING', 'DAMAGED'));
alter table site_entry add constraint chk_site_entry_arrived check (kind = 'RECEPTION' or asked_order_id is null and arrived is null);
create index ix_site_entry_asked_order on site_entry (asked_order_id) where asked_order_id is not null;
comment on column site_entry.asked_order_id is 'The order that the person on site recognised. A proposal: the office decides, and what is received is written by the office only.';
comment on column site_entry.arrived is 'ALL: everything is here. MISSING: a part is missing. DAMAGED: something is damaged. What the site saw, never a quantity.';
