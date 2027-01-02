-- T456 (ROAD-16 step 16): two companies do not sign the same contracts. What a new contract proposes belongs to the company; null = the value of HYDRA.
-- Nothing changes on a contract that exists.
alter table company_profile
  add column usual_sub_basis         text         check (usual_sub_basis in ('HT', 'TTC')),
  add column usual_sub_retention     numeric(5,2) check (usual_sub_retention between 0 and 20),
  add column usual_sub_advance_cap   numeric(5,2) check (usual_sub_advance_cap between 0 and 50),
  add column usual_sub_supply        text         check (usual_sub_supply in ('DEDUCT', 'OFFERED', 'ASK')),
  add column usual_sub_back_days     int          check (usual_sub_back_days between 0 and 3650),
  add column usual_market_retention  numeric(5,2) check (usual_market_retention between 0 and 20),
  add column usual_market_base       text         check (usual_market_base in ('HT', 'TTC'));
comment on column company_profile.usual_sub_back_days is 'T456: days between the réception and the day when the retention of a subcontractor is given back, proposed on a new contract.';

-- The look of the number was for the order only.
alter table number_format drop constraint number_format_doc_type_check;
alter table number_format add constraint number_format_doc_type_check check (doc_type in ('BC', 'BP', 'OP', 'RC', 'PV'));
