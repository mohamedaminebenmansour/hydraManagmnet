-- V199 — T303 (docs/modules/document/acces-dossiers.md, D352): the values of HYDRA for the folders, second edition.
-- The chef de chantier opens the plans and the data sheets, the storekeeper reads and adds to « Bons de livraison ».
-- A new company starts with it. A company already there keeps the first edition until its gérant accepts: nothing opens in silence.
alter table organization add column folder_edition smallint not null default 2 check (folder_edition in (1, 2));
alter table organization add column folder_edition_said_at timestamptz;
comment on column organization.folder_edition is 'Values of HYDRA followed for the folders (FolderDefaults.ALSO needs 2).';
comment on column organization.folder_edition_said_at is 'When the gérant answered the proposal, yes or no. Null: it is still shown on the home page.';

update organization set folder_edition = 1;
