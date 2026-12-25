-- T156 (D274): who approves a payment, by amount, chosen in one press. Null: nothing chosen, the circuit of before (the gérant approves every payment).
-- The steps stay in the one engine (process_template): this only keeps what the company chose, to show it and to change it.
alter table company_profile
  add column if not exists pay_circuit text check (pay_circuit in ('SOUPLE', 'EQUILIBREE', 'STRICTE')),
  add column if not exists pay_finance_upto numeric(18,3) check (pay_finance_upto >= 0),
  add column if not exists pay_owner_above  numeric(18,3) check (pay_owner_above >= pay_finance_upto);
