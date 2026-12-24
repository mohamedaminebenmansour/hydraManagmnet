-- V141 — T140 (docs/modules/field/images-telephone.md, D262): a picture for each trade and each article on the phone, for people who do not read.
-- HYDRA chooses it from the words of the name (field/WorkPictures); these columns keep only what the company changed. null = the rule decides.
alter table site_resource
  add column if not exists picture text check (picture ~ '^[a-zA-Z]{2,20}$'),
  add column if not exists name_ar text check (length(name_ar) between 2 and 60),
  add column if not exists name_en text check (length(name_en) between 2 and 60);
comment on column site_resource.picture is 'Picture chosen by the company; null = the rule of WorkPictures';
comment on column site_resource.name_ar is 'Name in Arabic written by the company; null = the word of WorkPictures when the trade is known';

alter table project_article add column if not exists picture text check (picture ~ '^[a-zA-Z]{2,20}$');
comment on column project_article.picture is 'Picture chosen by the company; null = the rule of WorkPictures';
