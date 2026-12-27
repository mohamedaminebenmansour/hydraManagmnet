-- V189 — T246 (docs/modules/letter/papiers.md DP8, docs/modules/purchase/agrements.md AG7, D323): the paper itself, joined to its line.
-- The last one only: an older paper stays in the documents of the chantier, and the history of the line keeps its link.
alter table material_approval add column document_id uuid references document(id);
alter table dated_paper add column document_id uuid references document(id);
comment on column material_approval.document_id is 'The answer of the client, or the file sent to them.';
comment on column dated_paper.document_id is 'The paper in force.';
create index ix_material_approval_document on material_approval (document_id) where document_id is not null;
create index ix_dated_paper_document on dated_paper (document_id) where document_id is not null;
