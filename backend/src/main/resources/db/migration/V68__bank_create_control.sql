-- V68 — Money V1.2 (D141): how a movement created from a bank line is controlled, chosen per company.
--   NONE     : created at once (one-person company);
--   REVIEW   : created at once; above the self-post limit and not by the gérant it goes to « À vérifier »
--              for who closes the month (default: the bank already proves amount and date);
--   APPROVAL : above the limit and not by the gérant it is only proposed; another person validates it.
-- Same limit as the self-post rule (company_profile.cash_self_post_limit, V66).

alter table company_profile
  add column if not exists bank_create_control text not null default 'REVIEW'
    check (bank_create_control in ('NONE', 'REVIEW', 'APPROVAL'));

alter table bank_line
  add column if not exists review_needed        boolean not null default false,
  add column if not exists reviewed_by          uuid references app_user(id),
  add column if not exists reviewed_at          timestamptz,
  add column if not exists proposed_by          uuid references app_user(id),
  add column if not exists proposed_at          timestamptz,
  add column if not exists proposed_label       text,
  add column if not exists proposed_nature      text,
  add column if not exists proposed_party_id    uuid references party(id),
  add column if not exists proposed_project_id  uuid references project(id),
  add column if not exists proposed_money_kind  text;

alter table bank_line drop constraint if exists chk_bank_line_review;
alter table bank_line add constraint chk_bank_line_review
  check ((reviewed_at is null) = (reviewed_by is null) and (reviewed_at is null or review_needed));

create index if not exists idx_bank_line_to_review on bank_line (org_id)
  where review_needed and reviewed_at is null;
create index if not exists idx_bank_line_to_approve on bank_line (org_id)
  where proposed_by is not null and status = 'UNMATCHED';
