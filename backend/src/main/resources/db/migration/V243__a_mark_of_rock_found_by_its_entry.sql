-- T415: every list of what waits asks « is this entry the mark of a rock? » (NotedEntry). No row changes.
create index ix_lin_rock_mark_entry on lin_rock_mark (entry_id) where entry_id is not null;
