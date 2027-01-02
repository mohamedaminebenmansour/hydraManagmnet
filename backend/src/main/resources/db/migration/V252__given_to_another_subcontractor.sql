-- V252 — T445 (docs/modules/stock/entre-ses-mains.md EM10): « Donné à un autre ». One act, two moves of the ledger: it leaves his account and enters the other one, or nothing is written.
alter table holder_act drop constraint holder_act_kind_check;
alter table holder_act add constraint holder_act_kind_check check (kind in ('RETURN', 'OFFCUT', 'LOSS', 'OWED', 'LENT', 'BORROWED'));
alter table holder_act drop constraint chk_holder_act_reason;
alter table holder_act add constraint chk_holder_act_reason check (kind in ('RETURN', 'LENT', 'BORROWED') or length(trim(reason)) >= 3);
alter table holder_act add column twin_move_id uuid references stock_move(id);
alter table holder_act add constraint chk_holder_act_twin check ((kind in ('LENT', 'BORROWED')) = (twin_move_id is not null));
create unique index uq_holder_act_twin on holder_act (twin_move_id) where twin_move_id is not null;
comment on column holder_act.twin_move_id is 'T445: the move on the account of the other subcontractor. Both are written, and both are taken back, together.';
