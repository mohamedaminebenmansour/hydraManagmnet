-- T344 (docs/modules/place/problemes.md PB3): one list of problem kinds for the tickets, the map, the voices and the phone.

-- 1. The code of a kind of the first day. It stays when the company changes the word, so a phone that kept the old list is still understood.
alter table company_list_item add column code text check (code ~ '^[A-Z_]{3,30}$');
comment on column company_list_item.code is 'Kinds of problem of the first day only: never changes, even when the word does. Empty = added by the company.';
create unique index uq_company_list_item_code on company_list_item (org_id, list, code) where code is not null;

update company_list_item i set code = k.code
  from (values ('MATERIEL_MANQUANT', 'matériel manquant'), ('PANNE_ENGIN', 'panne d''engin'), ('EQUIPE_ABSENTE', 'équipe absente'), ('RESEAU_TROUVE', 'réseau existant trouvé'), ('ROCHER', 'rocher'),
               ('EAU_TRANCHEE', 'eau dans la tranchée'), ('EBOULEMENT', 'tranchée qui s''éboule'), ('JOINT', 'joint ou soudure'), ('ESSAI_RATE', 'essai raté'), ('TUYAU_ABIME', 'tuyau abîmé'),
               ('ACCES_TERRAIN', 'accès / riverains'), ('ERREUR_PLAN', 'erreur de plan'), ('METEO', 'météo'), ('AUTRE', 'autre'), ('FUITE', 'fuite')) k(code, label)
 where i.list = 'PROBLEM_KIND' and lower(i.label) = k.label;

-- 2. « Fuite » for the companies that already opened their list. The others read it with the list of the first day.
insert into company_list_item (org_id, list, label, code, sort_order)
select distinct org_id, 'PROBLEM_KIND', 'Fuite', 'FUITE', 105 from company_list_item where list = 'PROBLEM_KIND'
on conflict do nothing;

-- 3. The word of the day. Empty = written before: it keeps the word of its category.
alter table ticket add column category_word text check (length(trim(category_word)) between 2 and 80);
comment on column ticket.category_word is 'Kind of the problem as the company named it on that day. A word changed later does not change it.';
