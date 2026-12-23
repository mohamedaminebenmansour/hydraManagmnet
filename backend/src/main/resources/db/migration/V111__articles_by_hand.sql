-- V111 — T91 (docs/modules/project/articles-a-la-main.md, D218): one article added, removed or stopped by hand.
--   1. a price the client has not signed yet stays apart from the market;
--   2. an article already used is stopped, never deleted: it keeps its history and nothing new is put on it;
--   3. above which change of the market HYDRA says that an avenant is needed: one figure per chantier.

alter table bordereau_line
  add column if not exists provisional boolean not null default false,
  add column if not exists add_reason  text check (add_reason in ('FORGOTTEN', 'AMENDMENT', 'NEW_PRICE'));

alter table project_article
  add column if not exists stopped_at  timestamptz,
  add column if not exists stopped_by  uuid references app_user(id),
  add column if not exists stop_reason text;
alter table project_article drop constraint if exists chk_project_article_stop;
alter table project_article add constraint chk_project_article_stop check ((stopped_at is null) = (stop_reason is null));

-- null: no alert.
alter table project add column if not exists amendment_alert_rate numeric(5,2) default 20 check (amendment_alert_rate between 0 and 999);

-- V105 + provisional and stopped. The amount of a provisional price is null: it is not in the market until the client signs it.
create or replace view bordereau_article with (security_invoker = true) as
select x.org_id, x.project_id, x.lot, x.article_id::text as article_key,
       concat_ws(' — ', nullif(trim(x.article_no), ''), x.designation) as article_label,
       x.sort_order, case when not x.provisional then x.quantity * x.unit_price end as amount, x.quantity, x.unit,
       x.provisional, x.stopped
  from (select l.org_id, v.project_id, l.article_id, l.section_path, l.article_no, l.designation, l.sort_order, l.quantity, l.unit_price, l.unit,
               l.provisional, a.stopped_at is not null as stopped,
               coalesce(case when min(l.section_path[1]) over w is not distinct from max(l.section_path[1]) over w
                             then l.section_path[2] end, l.section_path[1], 'Sans titre') as lot
          from bordereau_version v join bordereau_line l on l.version_id = v.id left join project_article a on a.id = l.article_id
         where v.status = 'ACTIVE'
        window w as (partition by v.id)) x
 where x.unit_price is not null or x.quantity is not null;
grant select on bordereau_article to hydra_app;
