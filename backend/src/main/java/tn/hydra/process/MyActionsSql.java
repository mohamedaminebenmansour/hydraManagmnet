package tn.hydra.process;

import tn.hydra.common.NotedEntry;
import tn.hydra.user.AppUser;

import java.util.List;
import java.util.UUID;

/**
 * The one definition of « what waits, and for whom ». The bell, « Mes actions » and the home page read it for one person (D155);
 * « Qui bloque quoi » reads it for the company and for each person (D196). So the pages always agree.
 * <p>The conditions compare with the row {@code me}: id, org_id, is_owner, all_visas (every pending visa, as the gérant sees
 * them) and sees_all (every waiting item, whoever must act). Only that row changes from one use to the other.
 * <p>A refused payment is sent again as a new payment: its line leaves when the same person makes a new one for the same
 * beneficiary and chantier, and after 30 days in any case, because a draft cannot be cancelled today.
 */
final class MyActionsSql {

    private MyActionsSql() {}

    /** CTE « mine »: my pending visas (minus my own requests) and the steps I completed. Fills {@code args}. */
    static String mine(AppUser me, List<Object> args) {
        boolean owner = Boolean.TRUE.equals(me.getIsOwner());
        args.addAll(List.of(me.getId(), me.getOrgId(), owner, owner));
        return "with me as (select ?::uuid as id, ?::uuid as org_id, ?::boolean as is_owner, ?::boolean as all_visas, false as sees_all)" + ITEMS;
    }

    /** CTE « mine »: everything that waits in the company of this person, whoever must act (and what this person decided). */
    static String company(AppUser me, List<Object> args) {
        args.addAll(List.of(me.getId(), me.getOrgId()));
        return "with me as (select ?::uuid as id, ?::uuid as org_id, true as is_owner, true as all_visas, true as sees_all)" + ITEMS;
    }

    /** CTE « mine », once per active person of the company: what each one may do. The gérant only gets the visas of the gérant. */
    static String each(AppUser me, List<Object> args) {
        args.add(me.getOrgId());
        return """
                with me as (select u.id, u.org_id, u.is_owner, false as all_visas, false as sees_all
                              from app_user u where u.org_id = ? and u.is_active)""" + ITEMS;
    }

    /** The same as {@link #each}, for these persons only: the notices look every 20 seconds (T184). */
    static String some(UUID org, UUID[] people, List<Object> args) {
        args.addAll(List.of(org, people));
        return """
                with me as (select u.id, u.org_id, u.is_owner, false as all_visas, false as sees_all
                              from app_user u where u.org_id = ? and u.is_active and u.id = any(?))""" + ITEMS;
    }

    private static final String ITEMS = """
            , off_parts as materialized (
              select m.code from org_module o join module_part m on m.module = o.module and m.kind = 'ACTION' where not o.enabled and o.org_id in (select org_id from me))
            -- T315: the work of a chantier waits for one person; asked once per chantier, never once per person or per entry
            , work_turn as materialized (
              select t.project_id, hydra_work_turn(t.project_id) as person from (select distinct w.project_id from site_entry w
               where w.org_id in (select org_id from me) and w.status = 'PENDING' and w.kind = 'WORK' offset 0) t)
            -- T350: what this person sent waits for another one
            , work_other as materialized (
              select t.project_id, t.person as author, hydra_work_turn(t.project_id, t.person) as person from (select f.project_id, f.person from work_turn f
               where exists (select 1 from site_entry w where w.project_id = f.project_id and w.author_id = f.person and w.status = 'PENDING' and w.kind = 'WORK') offset 0) t)
            -- T314 (vie-du-decompte.md CB11): the bills of the client to issue, or to hand in; found once, then the right of each person
            , bill_waits as materialized (
              select d.id, d.market_id, k.project_id, d.number, d.net, d.status, k.reference, w.waits,
                     case d.status when 'DRAFT' then d.created_at else coalesce((select max(s.created_at) from mkt_bill_step s where s.decompte_id = d.id and s.cancelled_at is null), d.issued_at) end as since
                from mkt_decompte d join mkt_market k on k.id = d.market_id cross join lateral (select hydra_bill_waits(d.id) as waits offset 0) w
               where d.org_id in (select org_id from me) and d.archived_at is null and not d.opening and k.archived_at is null and w.waits is not null)
            , mine as (
              select me.id as person_id, x.* from (
                -- roles: read once per person, so the exact question (hydra_holds_role) is asked only for a role this person has
                select w.*, array(select r.code from user_role ur join role r on r.id = ur.role_id where ur.user_id = w.id) as roles from me w) me
              cross join lateral (
                select psi.id as step_instance_id, pi.id as instance_id, pi.project_id, p.name as project_name,
                       pi.subject_type, pi.subject_id, pt.name as template_name,
                       psi.name as step_name, psi.status as step_status, psi.assignee_role,
                       psi.started_at, psi.completed_at,
                       (psi.status = 'PENDING' and psi.started_at is not null and pts.due_days is not null
                            and psi.started_at < now() - (pts.due_days * interval '1 day')
                            or psi.status = 'PENDING' and coalesce(sr.waits_long, false)) as late,
                       case pi.subject_type
                            when 'CASH_MOVEMENT' then cm.label
                            when 'PURCHASE_ORDER' then coalesce(po.reference, 'Bon de commande')
                                                       || coalesce(' — ' || sp.name, '') || coalesce(', ' || hydra_order_price_word(pi.id), '')
                            when 'TICKET' then tk.title
                            when 'SITE_REQUEST' then concat_ws(' ', trim(to_char(sr.quantity, 'FM999999990.999'), '.'), sr.unit, sr.what)
                       end as subject_label,
                       case pi.subject_type
                            when 'CASH_MOVEMENT' then cm.amount
                            when 'PURCHASE_ORDER' then coalesce(pi.asked_amount, case when hydra_order_price_word(pi.id) is null then hydra_order_amount(po.id) end)
                       end as subject_amount,
                       case when psi.status = 'PENDING' and pi.status = 'RUNNING' then 'TODO' else 'DONE' end as bucket
                  from process_step_instance psi
                  join process_instance pi on pi.id = psi.instance_id
                  join project p on p.id = pi.project_id
                  join process_template pt on pt.id = pi.template_id
                  left join process_version_step pts
                         on pts.version_id = pi.version_id and pts.step_order = psi.step_order
                  left join cash_movement cm on pi.subject_type = 'CASH_MOVEMENT' and cm.id = pi.subject_id
                  left join purchase_order po on pi.subject_type = 'PURCHASE_ORDER' and po.id = pi.subject_id
                  left join party sp on sp.id = po.supplier_party_id
                  left join site_request_now sr on pi.subject_type = 'SITE_REQUEST' and sr.id = pi.subject_id
                  left join ticket tk on pi.subject_type = 'TICKET' and tk.id = pi.subject_id
                 where pi.org_id = me.org_id
                   and (
                     (psi.status = 'PENDING' and pi.status = 'RUNNING'
                      and (
                        me.all_visas
                        or psi.assignee_user_id = me.id
                        or (psi.assignee_user_id is null
                            and (psi.assignee_role = any (me.roles) and hydra_holds_role(pi.project_id, me.id, psi.assignee_role)
                                 or me.is_owner and psi.assignee_role = 'OWNER'))
                        or (psi.assignee_user_id is not null and exists (
                              select 1 from project_role_named pra
                                join app_user au on au.id = pra.user_id
                               where pra.project_id = pi.project_id
                                 and upper(pra.role_code) = upper(psi.assignee_role)
                                 and pra.substitute_user_id = me.id and pra.user_id = psi.assignee_user_id
                                 and (au.is_active = false
                                      or (au.absent_until is not null and au.absent_until >= current_date))))
                      )
                      and not (not me.is_owner and (pi.created_by = me.id or coalesce(po.created_by = me.id, false)) and psi.step_key not in ('DRAFT', 'POST', 'SERVICE')))
                     or (psi.status in ('DONE', 'REJECTED') and psi.completed_by = me.id)
                   )
                union all
                select cm.id, null::uuid, coalesce(cm.project_id, tp.project_id), coalesce(tpp.name, 'Bureau'),
                       'CASH_TRANSIT', cm.id, 'Réception d''argent',
                       'Argent à réceptionner', case when cm.status = 'IN_TRANSIT' then 'PENDING' else 'DONE' end,
                       null::text, cm.posted_at, cm.received_at,
                       (cm.status = 'IN_TRANSIT' and cm.posted_at < now() - interval '2 days'),
                       coalesce(cm.number || ' — ', '') || coalesce(fp.name, '') || ' → ' || tp.name,
                       cm.amount,
                       case when cm.status = 'IN_TRANSIT' then 'TODO' else 'DONE' end
                  from cash_movement cm
                  join cash_pot tp on tp.id = cm.to_pot_id
                  left join cash_pot fp on fp.id = cm.from_pot_id
                  left join project tpp on tpp.id = coalesce(cm.project_id, tp.project_id)
                 where cm.org_id = me.org_id
                   and ((cm.status = 'IN_TRANSIT' and (me.sees_all or tp.holder_id = me.id)) or cm.received_by = me.id)
                union all
                select bl.id, null::uuid, null::uuid, bp.name, 'BANK_LINE', bl.id, 'Rapprochement bancaire',
                       'Ligne bancaire à expliquer depuis plus de 90 jours', 'PENDING', null::text,
                       bl.op_date::timestamptz, null::timestamptz, true,
                       to_char(bl.op_date, 'DD/MM/YYYY') || ' — ' || bl.label, bl.amount, 'TODO'
                  from bank_line bl
                  join cash_pot bp on bp.id = bl.pot_id
                  left join cash_movement bm on bm.id = bl.movement_id
                 where bl.org_id = me.org_id and (bl.status = 'UNMATCHED' or coalesce(bm.status, '') = 'VOID' or exists (select 1 from bank_line_part bx join cash_movement bv on bv.id = bx.movement_id where bx.bank_line_id = bl.id and bv.status = 'VOID'))
                   and bl.op_date < current_date - 90
                   and (me.is_owner or exists (
                         select 1 from user_role ur3 join role_permission rp3 on rp3.role_id = ur3.role_id
                          where ur3.user_id = me.id and rp3.permission_id = 'PERIOD_CLOSE'))
                union all
                select rl.id, null::uuid, null::uuid, rp.name, 'BANK_REVIEW', rl.id, 'Rapprochement bancaire',
                       'Opération créée depuis la banque à vérifier', 'PENDING', null::text,
                       rl.matched_at, null::timestamptz, rl.matched_at < now() - interval '2 days',
                       coalesce((select string_agg(rm.number, ', ' order by rm.number) from cash_movement rm where rm.id = rl.movement_id or rm.id in (select rx.movement_id from bank_line_part rx where rx.bank_line_id = rl.id)) || ' — ', '') || rl.label, rl.amount, 'TODO'
                  from bank_line rl
                  join cash_pot rp on rp.id = rl.pot_id
                 where rl.org_id = me.org_id and rl.review_needed and rl.reviewed_at is null and rl.status <> 'UNMATCHED'
                   and not exists (select 1 from cash_movement rm where rm.status = 'VOID' and (rm.id = rl.movement_id or rm.id in (select rx.movement_id from bank_line_part rx where rx.bank_line_id = rl.id)))
                   and (me.sees_all or rl.matched_by is distinct from me.id and not exists (
                         select 1 from hydra_line_checks(rl.id) ck where ck.made_by = me.id))
                   and (me.is_owner or exists (
                         select 1 from user_role ur4 join role_permission rp4 on rp4.role_id = ur4.role_id
                          where ur4.user_id = me.id and rp4.permission_id = 'PERIOD_CLOSE'))
                union all
                select al.id, null::uuid, null::uuid, ap.name, 'BANK_APPROVAL', al.id, 'Rapprochement bancaire',
                       'Opération bancaire à valider (deuxième personne)', 'PENDING', null::text,
                       al.proposed_at, null::timestamptz, al.proposed_at < now() - interval '2 days',
                       to_char(al.op_date, 'DD/MM/YYYY') || ' — ' || coalesce(al.proposed_label, al.label), al.amount, 'TODO'
                  from bank_line al
                  join cash_pot ap on ap.id = al.pot_id
                 where al.org_id = me.org_id and al.proposed_by is not null and al.status = 'UNMATCHED'
                   and (me.sees_all or al.proposed_by <> me.id)
                   and (me.is_owner or exists (
                         select 1 from user_role ur5 join role_permission rp5 on rp5.role_id = ur5.role_id
                          where ur5.user_id = me.id and rp5.permission_id = 'BANK_RECONCILE'))
                union all
                -- T125: money received or sent, written by someone who may not validate it alone (cash_self_post_limit)
                select nm.id, null::uuid, nm.project_id, coalesce(nj.name, 'Bureau'), 'MONEY_CHECK', nm.id,
                       'Opération d''argent', case nm.movement_type when 'IN' then 'Argent reçu à valider' else 'Envoi d''argent à valider' end,
                       'PENDING', null::text, nm.created_at, null::timestamptz, nm.created_at < now() - interval '2 days',
                       coalesce(nm.label, np.name, 'Opération'), nm.amount, 'TODO'
                  from cash_movement nm join app_user nu on nu.id = nm.created_by
                  left join project nj on nj.id = nm.project_id left join party np on np.id = nm.party_id
                 where nm.org_id = me.org_id and nm.status = 'DRAFT' and nm.movement_type in ('IN', 'TRANSFER') and nm.process_instance_id is null
                   and not nu.is_owner and (me.sees_all or nu.id <> me.id)
                   and (nm.amount > coalesce((select cp.cash_self_post_limit from company_profile cp where cp.org_id = nm.org_id), 1000)
                        or not hydra_has_permission(nu.id, 'CASH_POST') or nm.movement_type = 'TRANSFER' and hydra_partner_above(nm.org_id, nm.to_pot_id, nm.amount))
                   and (me.is_owner or nm.movement_type <> 'TRANSFER' or not hydra_partner_above(nm.org_id, nm.to_pot_id, nm.amount))   -- D354: only the gérant sends it
                   and (me.is_owner or hydra_has_permission(me.id, 'CASH_POST')
                        and hydra_sees_money(nm.project_id, nm.from_pot_id, nm.to_pot_id, nm.created_by, me.id))
                union all
                select mr.id, null::uuid, coalesce(mr.project_id, mp.project_id), coalesce(mj.name, 'Bureau'), 'MONEY_REQUEST', mr.id,
                       'Demande d''argent', 'Argent demandé par le chantier', 'PENDING', null::text, mr.created_at, null::timestamptz,
                       mr.created_at < now() - interval '2 days', concat_ws(' — ', mp.name, left(mr.reason, 80)), mr.amount, 'TODO'
                  from money_request mr join cash_pot mp on mp.id = mr.pot_id left join project mj on mj.id = coalesce(mr.project_id, mp.project_id)
                 where mr.org_id = me.org_id and mr.status = 'PENDING' and (me.sees_all or mr.asked_by <> me.id)
                   and (me.is_owner or hydra_has_permission(me.id, 'CASH_POST') and hydra_sees_pot(mr.pot_id, me.id))
                union all
                select sc.id, null::uuid, sp1.project_id, coalesce(sj.name, 'Bureau'), 'CASH_COUNT', sp1.id,
                       'Comptage de caisse', 'Comptage surprise à faire', 'PENDING', null::text,
                       sc.requested_at, null::timestamptz, sc.requested_at < now() - interval '2 days',
                       sp1.name || coalesce(' — ' || sc.request_note, ''), null::numeric, 'TODO'
                  from cash_count sc join cash_pot sp1 on sp1.id = sc.pot_id left join project sj on sj.id = sp1.project_id
                 where sc.org_id = me.org_id and sc.status = 'REQUESTED' and (me.sees_all or sc.assigned_to = me.id)
                union all
                select dp.id, null::uuid, dp.project_id, coalesce(dj.name, 'Bureau'), 'CASH_COUNT', dp.id,
                       'Comptage de caisse', 'Compter ma caisse', 'PENDING', null::text, d.due_at, null::timestamptz,
                       d.due_at < now() - dp.count_every_days * interval '1 day', dp.name, null::numeric, 'TODO'
                  from cash_pot dp left join project dj on dj.id = dp.project_id
                  cross join lateral (
                    select greatest(dp.count_since, (select max(lc.counted_at) from cash_count lc
                                                      where lc.pot_id = dp.id and lc.status = 'COUNTED'))
                           + dp.count_every_days * interval '1 day' as due_at) d
                 where dp.org_id = me.org_id and (me.sees_all or dp.holder_id = me.id) and dp.active and dp.count_every_days is not null
                   and d.due_at < now()
                union all
                select gc.id, null::uuid, gp.project_id, coalesce(gj.name, 'Bureau'), 'CASH_SIGN', gc.id,
                       'Comptage de caisse', case when gc.handover_to is not null and gc.handover_signed_at is null
                            then 'Signer la remise de caisse' else 'Signer le comptage de ma caisse' end,
                       'PENDING', null::text, gc.counted_at, null::timestamptz,
                       gc.counted_at < now() - interval '2 days', gc.number || ' — ' || gp.name, gc.counted_amount, 'TODO'
                  from cash_count gc join cash_pot gp on gp.id = gc.pot_id left join project gj on gj.id = gp.project_id
                 where gc.org_id = me.org_id and gc.status = 'COUNTED'
                   and ((me.sees_all or gc.holder_id = me.id) and gc.counted_by <> gc.holder_id and gc.signed_at is null
                        or (me.sees_all or gc.handover_to = me.id) and gc.handover_to is not null and gc.handover_signed_at is null)
                union all
                select eg.id, null::uuid, ep.project_id, coalesce(ej.name, 'Bureau'), 'CASH_GAP', eg.id,
                       'Écart de caisse', 'Écart à décider', 'PENDING', null::text, eg.created_at, null::timestamptz,
                       eg.created_at < now() - interval '7 days', ep.name, eg.amount, 'TODO'
                  from cash_gap eg join cash_pot ep on ep.id = eg.pot_id left join project ej on ej.id = ep.project_id
                 where eg.org_id = me.org_id and eg.status = 'OPEN'
                   and (me.is_owner or (exists (
                         select 1 from user_role ur6 join role_permission rp6 on rp6.role_id = ur6.role_id
                          where ur6.user_id = me.id and rp6.permission_id = 'CASH_GAP_DECIDE')
                        and eg.holder_id is distinct from me.id and hydra_sees_pot(eg.pot_id, me.id)))
                union all
                select pr.id, null::uuid, null::uuid, 'Bureau', 'PARTY_RIB', pr.party_id, 'RIB d''un tiers',
                       'RIB à vérifier et à valider', 'PENDING', null::text, pr.proposed_at, null::timestamptz,
                       pr.proposed_at < now() - interval '2 days', rt.name, null::numeric, 'TODO'
                  from party_rib pr join party rt on rt.id = pr.party_id
                 where pr.org_id = me.org_id and pr.status = 'PROPOSED'
                   and (me.is_owner or (pr.proposed_by <> me.id and exists (
                         select 1 from user_role ur7 join role_permission rp7 on rp7.role_id = ur7.role_id
                          where ur7.user_id = me.id and rp7.permission_id = 'RIB_APPROVE')))
                union all
                -- T461: a transfer waits for another person to look at the account; who decides the payment itself reads it on that page, and is not told twice
                select aw.movement_id, null::uuid, aw.project_id, coalesce(awj.name, 'Bureau'), 'PAY_ACCOUNT', aw.movement_id, 'Virement',
                       'Compte bancaire à vérifier', 'PENDING', null::text, aw.created_at, null::timestamptz, aw.created_at < now() - interval '2 days', awt.name, aw.amount, 'TODO'
                  from payment_account_waits aw join party awt on awt.id = aw.party_id left join project awj on awj.id = aw.project_id
                 where aw.org_id = me.org_id and exists (select 1 from process_instance wi where wi.id = aw.process_instance_id and wi.status = 'RUNNING')
                   and (not me.is_owner and not me.all_visas or exists (select 1 from process_step_instance wo where wo.instance_id = aw.process_instance_id and wo.status = 'PENDING'
                         and wo.started_at is not null and wo.assignee_user_id in (aw.created_by, aw.rib_by, aw.waiting_by)))      -- the gérant: only when who decides may not check it
                   and me.id <> aw.created_by and aw.rib_by is distinct from me.id and aw.waiting_by is distinct from me.id
                   and (hydra_has_permission(me.id, 'RIB_APPROVE') or hydra_has_permission(me.id, 'CASH_POST'))
                   and (aw.project_id is null or hydra_sees_project(aw.project_id, me.id, 'CASH_READ')) and hydra_sees_pot(aw.from_pot_id, me.id)
                   and not exists (select 1 from process_step_instance ws where ws.instance_id = aw.process_instance_id and ws.status = 'PENDING' and ws.started_at is not null
                                    and (ws.assignee_user_id = me.id or ws.assignee_user_id is null and ws.assignee_role = any (me.roles)))
                union all
                select se.id, null::uuid, se.project_id, sj.name, 'SITE_ENTRY', se.id, 'Saisie de terrain',
                       case se.kind when 'RECEPTION' then 'Livraison à vérifier' when 'WORK' then 'Travaux à vérifier' when 'PAPER' then 'Papier à classer'
                                    else 'Bon de caisse à vérifier' end,
                       case se.status when 'PENDING' then 'PENDING' when 'ACCEPTED' then 'DONE' else 'REJECTED' end, null::text,
                       se.received_at, se.decided_at, se.status = 'PENDING' and se.received_at < now() - interval '2 days',
                       concat_ws(' — ', case when se.quantity is not null then concat_ws(' ', trim(to_char(se.quantity, 'FM999999990.999'), '.'), se.uom) end,
                                 coalesce(se.article_label, case when se.asked_article_id is not null then (select b.article_label from bordereau_article b where b.org_id = se.org_id and b.project_id = se.project_id and b.article_key = se.asked_article_id::text limit 1) end),
                                 se.paper_ref, se.party_name, left(se.note, 80)), se.amount,
                       case when se.status = 'PENDING' then 'TODO' else 'DONE' end
                  from site_entry se join project sj on sj.id = se.project_id
                 where se.org_id = me.org_id and (se.decided_by = me.id
                                          or """ + NotedEntry.waits("se") + """
                       and se.kind = 'WORK' and (me.sees_all or me.all_visas or exists (select 1 from work_turn wt where wt.project_id = se.project_id and wt.person = me.id and wt.person <> se.author_id)
                                                               or exists (select 1 from work_other wo where wo.project_id = se.project_id and wo.author = se.author_id and wo.person = me.id))
                                          or se.status = 'PENDING' and se.kind <> 'WORK' and (se.author_id <> me.id or se.kind = 'PAPER' or me.is_owner or hydra_may_check_own(me.org_id, me.id)) and (se.project_id, coalesce('PAPER_' || se.paper_kind, se.kind)) in (
                                               select t.project_id, t.what from (select distinct w.project_id, coalesce('PAPER_' || w.paper_kind, w.kind) as what from site_entry w
                                                                                  where w.org_id = me.org_id and w.status = 'PENDING' and w.kind <> 'WORK' offset 0) t
                                                where hydra_can_check_entry(t.project_id, t.what, me.id)))
                union all
                -- T164: an accepted request of the chantier waits for the store, the buyer or the person who organises
                select sq.id, null::uuid, sq.project_id, qj.name, 'SITE_NEED', sq.id, 'Demande du chantier',
                       case sq.serve when 'STORE' then 'À préparer au dépôt' when 'BUY' then 'À commander' else 'À organiser' end, 'PENDING', null::text, sq.accepted_at, null::timestamptz,
                       sq.waits_long, concat_ws(' ', trim(to_char(sq.quantity, 'FM999999990.999'), '.'), sq.unit, sq.what), null::numeric, 'TODO'
                  from site_request_now sq join project qj on qj.id = sq.project_id
                  join lateral (with once as materialized (select t.project_id, t.serve, t.serve_by from (select distinct r.project_id, r.serve, r.serve_by from site_request r where r.org_id = me.org_id and r.status = 'ACCEPTED' offset 0) t
                                 where me.sees_all or hydra_request_turn(t.project_id, t.serve, t.serve_by, me.id)) select * from once) turn
                    on turn.project_id = sq.project_id and turn.serve is not distinct from sq.serve and turn.serve_by is not distinct from sq.serve_by
                 where sq.org_id = me.org_id and sq.state = 'SERVE' and sq.stage is null
                union all
                -- T176: a message of the chantier waits for who listens; a question waits for who spoke
                select vm.id, null::uuid, vm.project_id, vj.name, 'VOICE', vm.id, 'Message du chantier', case vm.status when 'ASKED' then 'Réponse attendue' else 'À écouter' end, 'PENDING', null::text,
                       vm.waits_since, null::timestamptz, vm.late, hydra_speaker(coalesce(vu.full_name, vu.email), vt.name, vm.sender_name), null::numeric, 'TODO'
                  from site_message_now vm join project vj on vj.id = vm.project_id left join app_user vu on vu.id = vm.sender_id left join party vt on vt.id = vm.party_id
                  -- T187: whose turn it is, asked once per chantier, never once per message
                  join lateral (with once as materialized (select t.project_id, t.held_by from (select distinct s.project_id, s.held_by from site_message s where s.org_id = me.org_id and s.status in ('OPEN', 'ASKED') offset 0) t
                                 where me.sees_all or (me.is_owner or hydra_listens(t.project_id, me.id)) and hydra_message_turn(t.project_id, t.held_by, me.id)) select * from once) turn
                    on turn.project_id = vm.project_id and turn.held_by is not distinct from vm.held_by
                 where vm.org_id = me.org_id and (vm.status = 'OPEN' or vm.status = 'ASKED' and vm.sender_id is null)
                union all
                select va.id, null::uuid, va.project_id, aj.name, 'VOICE_REPLY', va.id, 'Votre message', 'Répondre à la question du bureau', 'PENDING', null::text,
                       va.waits_since, null::timestamptz, va.late, null::text, null::numeric, 'TODO'
                  from site_message_now va join project aj on aj.id = va.project_id
                 where va.org_id = me.org_id and va.status = 'ASKED' and va.sender_id is not null and (me.sees_all or va.sender_id = me.id)
                union all
                select sw.id, null::uuid, sw.project_id, wj.name, 'NEED_WHY', sw.id, 'Demande urgente',
                       'Dire pourquoi c''était urgent', 'PENDING', null::text, sw.accepted_at, null::timestamptz, sw.explain_before < now(), sw.what, null::numeric, 'TODO'
                  from site_request sw join project wj on wj.id = sw.project_id
                 where sw.org_id = me.org_id and sw.status = 'ACCEPTED' and sw.explain_before is not null and sw.explained_at is null and (me.sees_all or sw.asked_by = me.id)
                union all
                select cr.id, null::uuid, cr.project_id, xj.name, 'CASH_TO_FIX', cr.id, 'Paiement refusé',
                       'Paiement refusé à corriger', 'PENDING', null::text, xp.updated_at, null::timestamptz,
                       xp.updated_at < now() - interval '7 days', cr.label, cr.amount, 'TODO'
                  from cash_movement cr join project xj on xj.id = cr.project_id
                  cross join lateral (select i.status, i.created_by, i.updated_at from process_instance i
                                       where i.org_id = cr.org_id and i.subject_type = 'CASH_MOVEMENT' and i.subject_id = cr.id
                                       order by i.created_at desc limit 1) xp
                 where cr.org_id = me.org_id and cr.status = 'DRAFT' and xp.status = 'REJECTED' and (me.sees_all or xp.created_by = me.id)
                   and xp.updated_at > now() - interval '30 days'
                   and not exists (select 1 from cash_movement nw
                                    where nw.org_id = cr.org_id and nw.created_by = xp.created_by and nw.movement_type = 'OUT'
                                      and nw.project_id = cr.project_id and nw.party_id is not distinct from cr.party_id
                                      and nw.created_at > xp.updated_at)
                union all
                select oo.id, null::uuid, oo.project_id, oj.name, 'ORDER_TO_FIX', oo.id, 'Commande refusée',
                       'Commande refusée à corriger', 'PENDING', null::text, op.updated_at, null::timestamptz, op.updated_at < now() - interval '7 days',
                       coalesce(oo.reference, 'Bon de commande') || coalesce(' — ' || os.name, ''), null::numeric, 'TODO'
                  from purchase_order oo join project oj on oj.id = oo.project_id left join party os on os.id = oo.supplier_party_id
                  cross join lateral (select i.status, i.created_by, i.updated_at from process_instance i
                                       where i.org_id = oo.org_id and i.subject_type = 'PURCHASE_ORDER' and i.subject_id = oo.id
                                       order by i.created_at desc limit 1) op
                 where oo.org_id = me.org_id and oo.status = 'DRAFT' and op.status = 'REJECTED' and (me.sees_all or op.created_by = me.id)
                union all
                -- D351: a person of a circuit whose name no longer counts, until the gérant says yes or chooses somebody else
                select na.id, null::uuid, na.project_id, nap.name, 'ROLE_TO_NAME', na.project_id, 'Règles du chantier',
                       'Personne à confirmer', 'PENDING', null::text, na.stopped_at, null::timestamptz, false,
                       concat_ws(' : ', coalesce((select r.label from role r where r.code = upper(na.role_code) and (r.org_id is null or r.org_id = me.org_id) order by r.org_id nulls last limit 1), case na.role_code when 'WORK_CHECK' then 'Vérifie les travaux' else na.role_code end),
                                 nau.full_name), null::numeric, 'TODO'
                  from project_role_assignee na join project nap on nap.id = na.project_id join app_user nau on nau.id = na.user_id
                 where nap.org_id = me.org_id and na.stopped_at is not null and me.is_owner
                union all
                -- T314: only who may do it: MARKET_ISSUE to issue, MARKET_WRITE or CASH_DRAFT to say that it is handed in (CB10)
                select bw.id, null::uuid, bw.project_id, bj.name, case bw.waits when 'ISSUE' then 'BILL_ISSUE' else 'BILL_FILE' end, bw.market_id, 'Décompte du client',
                       case bw.waits when 'ISSUE' then 'Décompte à émettre' when 'AGAIN' then 'Renvoyé par le client, à déposer de nouveau' else 'Décompte à déposer chez le client' end,
                       'PENDING', null::text, bw.since, null::timestamptz, bw.since < now() - interval '7 days', 'Décompte n°' || bw.number || ' — ' || bw.reference, bw.net, 'TODO'
                  from bill_waits bw join project bj on bj.id = bw.project_id
                 where bj.org_id = me.org_id
                   and (me.sees_all or me.is_owner or hydra_has_permission(me.id, 'MARKET_READ') and exists (
                        select 1 from unnest(case bw.waits when 'ISSUE' then array['MARKET_ISSUE'] else array['MARKET_WRITE', 'CASH_DRAFT'] end) as may(perm)
                         where hydra_has_permission(me.id, may.perm) and hydra_sees_project(bw.project_id, me.id, may.perm)))
                union all
                -- T366: an attachement written waits for who may validate it; the page of the contract opens it
                select sa.id, null::uuid, sc1.project_id, saj.name, 'SUB_ATTACHMENT', sc1.id, 'Attachement', case when sa.over_asked_by is null then 'Attachement à valider' else 'Travail au-dessus du contrat à confirmer' end, 'PENDING', null::text,
                       sa.created_at, null::timestamptz, sa.created_at < now() - interval '7 days', 'Attachement n°' || sa.number || ' — ' || sat.name || ', ' || sc1.reference,
                       (select sum(round(sal.quantity * scl.unit_price, 3)) from sub_attachment_line sal join sub_contract_line scl on scl.id = sal.contract_line_id where sal.attachment_id = sa.id), 'TODO'
                  from sub_attachment sa join sub_contract sc1 on sc1.id = sa.contract_id and sc1.archived_at is null join project saj on saj.id = sc1.project_id join party sat on sat.id = sc1.party_id
                 where sa.org_id = me.org_id and sa.status = 'DRAFT' and sa.archived_at is null and sa.over_asked_by is distinct from me.id   -- T442: who asked may not confirm
                   and (me.sees_all or me.is_owner or hydra_has_permission(me.id, 'SUBCONTRACT_VALIDATE') and hydra_sees_project(sc1.project_id, me.id, 'SUBCONTRACT_VALIDATE'))
                union all
                -- T443: a retention to give back waits for the gérant
                select rk.id, null::uuid, sc2.project_id, rkj.name, 'SUB_RETENTION', sc2.id, 'Retenue de garantie', 'Retenue à rendre, à confirmer', 'PENDING', null::text,
                       rk.asked_at, null::timestamptz, rk.asked_at < now() - interval '7 days', 'Retenue de ' || rkt.name || ', ' || sc2.reference || ' — ' || replace(rk.done_percent::float8::text, '.', ',') || ' % du contrat fait', rk.amount, 'TODO'
                  from sub_retention_ask rk join sub_contract sc2 on sc2.id = rk.contract_id and sc2.archived_at is null join project rkj on rkj.id = sc2.project_id join party rkt on rkt.id = sc2.party_id
                 where rk.org_id = me.org_id and rk.status = 'OPEN' and me.is_owner
                union all
                -- T289: a problem or a task waits for who has it; done, for who reported it; without anybody, for who may give it
                select tq.id, null::uuid, tq.project_id, coalesce(tj.name, 'Bureau'), 'PROBLEM', tq.id, 'Problème',
                       case when tq.status = 'RESOLVED' then 'Réparé, à vérifier' when tq.assigned_to is null then 'À confier à quelqu''un' else 'À traiter' end, 'PENDING', null::text,
                       tq.created_at, null::timestamptz, coalesce(tq.due_at < current_date, false), tq.title, null::numeric, 'TODO'
                  from ticket tq left join project tj on tj.id = tq.project_id
                 where tq.org_id = me.org_id and tq.status not in ('CLOSED', 'CANCELLED', 'AS_BUILT')
                   and not exists (select 1 from process_instance ti where ti.subject_type = 'TICKET' and ti.subject_id = tq.id and ti.status = 'RUNNING')
                   and case when tq.status = 'RESOLVED' then me.sees_all or tq.created_by = me.id
                            when tq.assigned_to is not null then me.sees_all or tq.assigned_to = me.id or exists (select 1 from ticket_told tt where tt.ticket_id = tq.id and tt.user_id = me.id)
                            else tq.type in ('PROBLEME', 'RESERVE', 'DEMANDE') and (me.sees_all or me.is_owner or hydra_has_permission(me.id, 'TICKET_ASSIGN') and coalesce(tq.project_id, me.org_id) in (
                                 select t.place from (select distinct o.project_id, coalesce(o.project_id, me.org_id) as place from ticket o where o.org_id = me.org_id and o.assigned_to is null offset 0) t
                                  where t.project_id is null or hydra_sees_project(t.project_id, me.id, 'TICKET_ASSIGN'))) end
                   and (me.sees_all or me.is_owner or hydra_has_permission(me.id, 'TICKET_READ'))
              ) x
              where not exists (select 1 from off_parts f where f.code = x.subject_type)   -- T411: a module that is off asks nothing
            )
            """;
}
