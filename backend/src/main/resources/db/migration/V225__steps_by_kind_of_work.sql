-- V225 — T394 (docs/modules/place/grands-ouvrages.md GO5, GO6): a list of steps for each big work, and the picture of a step on the phone.
alter table company_list_item add column picture text check (length(picture) between 1 and 40);
comment on column company_list_item.picture is 'Chosen by the company for a step; null = HYDRA chooses it from the name (guard/StepPictures).';
alter table company_list_item drop constraint company_list_item_list_check;
alter table company_list_item add constraint company_list_item_list_check
  check (list in ('TEST', 'CLAUSE', 'LOSS_CAUSE', 'EXTRA_CAUSE', 'BRAND_REASON', 'WEEK_CAUSE', 'LINE_STEP', 'JUMP_REASON', 'PROBLEM_KIND', 'SPECIAL_KIND', 'TANK_STEP', 'STATION_STEP', 'OTHER_STEP'));
