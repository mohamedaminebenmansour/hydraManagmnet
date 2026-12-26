-- V170 — T183 (docs/modules/platform/vitesse.md, VI-6): the costs of a large company, on a server with hundreds of others.
-- The same view as V115, word for word, but the kind of the chantier is asked beside the line instead of a join: PostgreSQL thought « one chantier », had forty-two,
-- and read every payment again for each one (35 seconds). An invoice without chantier stays outside, as before.

create or replace view cost_part with (security_invoker = true) as
select d.org_id, d.kind, d.id, d.reference, d.doc_date, d.party_id, d.unpriced,
       coalesce(k.project_id, d.project_id) as project_id,
       coalesce(k.place, case when d.nature is null then 'TODO'
                              when (select p.kind from project p where p.id = d.project_id) = 'SIEGE' then 'COMPANY'
                              when exists (select 1 from bordereau_version v where v.project_id = d.project_id and v.status = 'ACTIVE') then 'TODO'
                              else 'OUT' end) as place,
       k.lot, k.article_key, k.article_label, coalesce(k.nature, d.nature) as nature,
       coalesce(k.percent, 100) as percent, k.doc_id is not null and k.doc_id <> d.id as inherited,
       d.committed * coalesce(k.percent, 100) / 100 as committed,
       d.cost * coalesce(k.percent, 100) / 100 as cost,
       d.paid * coalesce(k.percent, 100) / 100 as paid
  from cost_document d
  left join lateral (select x.doc_id from cost_key x where x.org_id = d.org_id and x.doc_id in (d.id, d.from1, d.from2)
                      order by case x.doc_id when d.id then 1 when d.from1 then 2 else 3 end limit 1) o on true
  left join cost_key k on k.org_id = d.org_id and k.doc_id = o.doc_id
 where d.project_id is not null
union all
select s.org_id, 'SUBCONTRACT', s.contract_id, s.reference, s.doc_date, s.party_id, false, s.project_id,
       case when b.lot is not null then 'LOT' when s.taken_off then 'SITE'
            when exists (select 1 from bordereau_version v where v.project_id = s.project_id and v.status = 'ACTIVE') then 'TODO' else 'OUT' end,
       b.lot, b.article_key, b.article_label, 'SOUS_TRAITANCE', 100::numeric, false, s.ht, s.ht, s.ht * coalesce(y.share, 0)
  from sub_cost s
  left join (select distinct on (org_id, project_id, article_key) org_id, project_id, article_key, lot, article_label
               from bordereau_article where article_key is not null order by org_id, project_id, article_key, sort_order) b
    on b.org_id = s.org_id and b.project_id = s.project_id and b.article_key = s.article_id::text
  left join (select t.org_id, t.project_id, t.contract_id, case when t.due > 0 then least(1, greatest(0, t.before + t.paid) / t.due) end as share
               from (select x.org_id, x.project_id, x.contract_id, sum(x.ttc) as due,
                            (select coalesce(sum(a.opening_paid), 0) from sub_attachment a
                              where a.contract_id = x.contract_id and a.opening and a.archived_at is null) as before,
                            (select coalesce(sum(m.amount), 0) from cash_movement m
                              where m.org_id = x.org_id and m.party_id = x.party_id and m.project_id = x.project_id and m.status = 'POSTED'
                                and m.movement_type = 'OUT' and m.reverses_id is null
                                and not hydra_sub_covered(x.contract_id, m.movement_date, coalesce(m.posted_at, m.created_at))
                                and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')) as paid
                       from sub_cost x group by x.org_id, x.project_id, x.contract_id, x.party_id) t) y
    on y.org_id = s.org_id and y.project_id = s.project_id and y.contract_id = s.contract_id;
