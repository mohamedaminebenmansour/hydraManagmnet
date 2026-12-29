-- T345 (docs/modules/platform/historique.md HI9): the journal reads what changed at the moment of each of its lines.
create index idx_change_log_moment on change_log (org_id, occurred_at);
