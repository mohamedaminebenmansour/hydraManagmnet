package tn.hydra.process;

import tn.hydra.user.AppUser;

import java.util.List;

/**
 * The one definition of « what waits for me », read by the bell, « Mes actions » and the home page (D155), so the three agree.
 * A refused payment is sent again as a new payment: its line leaves when the same person makes a new one for the same
 * beneficiary and chantier, and after 30 days in any case, because a draft cannot be cancelled today.
 */
final class MyActionsSql {

    private MyActionsSql() {}

    /** CTE « mine »: my pending visas (minus my own requests) and the steps I completed. Fills {@code args}. */
    static String mine(AppUser me, List<Object> args) {
        boolean owner = Boolean.TRUE.equals(me.getIsOwner());
        args.add(me.getOrgId());
        args.add(owner);
        args.add(me.getId());
        args.add(me.getId());
        args.add(me.getId());
        args.add(owner);
        args.add(me.getId());
        args.add(me.getId());
        // V1.1 (R3, D139): money on its way to a cash box I hold, and the receipts I confirmed.
        args.add(me.getOrgId());
        args.add(me.getId());
        args.add(me.getId());
        // V1.2 (`39` §9.1-4): bank lines unexplained for more than 90 days go to who closes the month.
        args.add(me.getOrgId());
        args.add(owner);
        args.add(me.getId());
        // D141: movements created from the bank to check (who closes the month), proposals to validate (another person).
        args.add(me.getOrgId());
        args.add(me.getId());
        args.add(owner);
        args.add(me.getId());
        args.add(me.getOrgId());
        args.add(me.getId());
        args.add(owner);
        args.add(me.getId());
        // V1.4 (D144): surprise count asked to me, my box to count, a count to sign, gaps to decide.
        args.add(me.getOrgId());
        args.add(me.getId());
        args.add(me.getOrgId());
        args.add(me.getId());
        args.add(me.getOrgId());
        args.add(me.getId());
        args.add(me.getId());
        args.add(me.getOrgId());
        args.add(owner);
        args.add(me.getId());
        args.add(me.getId());
        // V1.5 (D145): the RIB of a supplier proposed by someone else.
        args.add(me.getOrgId());
        args.add(owner);
        args.add(me.getId());
        args.add(me.getId());
        // V1.8 (D148): field entries I checked, and those I may check.
        args.add(me.getOrgId());
        args.add(me.getId());
        args.add(me.getId());
        // T19 (D155): my own requests that were refused.
        args.add(me.getOrgId());
        args.add(me.getId());
        args.add(me.getOrgId());
        args.add(me.getId());
        return """
                with mine as (
                  select psi.id as step_instance_id, pi.id as instance_id, pi.project_id, p.name as project_name,
                         pi.subject_type, pi.subject_id, pt.name as template_name,
                         psi.name as step_name, psi.status as step_status, psi.assignee_role,
                         psi.started_at, psi.completed_at,
                         (psi.status = 'PENDING' and psi.started_at is not null and pts.due_days is not null
                              and psi.started_at < now() - (pts.due_days * interval '1 day')) as late,
                         case pi.subject_type
                              when 'CASH_MOVEMENT' then cm.label
                              when 'PURCHASE_ORDER' then coalesce(po.reference, 'Bon de commande')
                                                         || coalesce(' — ' || sp.name, '')
                              when 'TICKET' then tk.title
                         end as subject_label,
                         case pi.subject_type
                              when 'CASH_MOVEMENT' then cm.amount
                              when 'PURCHASE_ORDER' then (select coalesce(sum(l.qty_ordered * coalesce(l.unit_price, 0)), 0)
                                                            from purchase_order_line l where l.purchase_order_id = po.id)
                         end as subject_amount,
                         case when psi.status = 'PENDING' and pi.status = 'RUNNING' then 'TODO' else 'DONE' end as bucket
                    from process_step_instance psi
                    join process_instance pi on pi.id = psi.instance_id
                    join project p on p.id = pi.project_id
                    join process_template pt on pt.id = pi.template_id
                    left join process_template_step pts
                           on pts.template_id = pi.template_id and pts.step_order = psi.step_order
                    left join cash_movement cm on pi.subject_type = 'CASH_MOVEMENT' and cm.id = pi.subject_id
                    left join purchase_order po on pi.subject_type = 'PURCHASE_ORDER' and po.id = pi.subject_id
                    left join party sp on sp.id = po.supplier_party_id
                    left join ticket tk on pi.subject_type = 'TICKET' and tk.id = pi.subject_id
                   where pi.org_id = ?
                     and (
                       (psi.status = 'PENDING' and pi.status = 'RUNNING'
                        and (
                          ? = true
                          or psi.assignee_user_id = ?
                          or (psi.assignee_user_id is null
                              and hydra_holds_role(pi.project_id, ?, psi.assignee_role))
                          or (psi.assignee_user_id is not null and exists (
                                select 1 from project_role_assignee pra
                                  join app_user au on au.id = pra.user_id
                                 where pra.project_id = pi.project_id
                                   and upper(pra.role_code) = upper(psi.assignee_role)
                                   and pra.substitute_user_id = ? and pra.user_id = psi.assignee_user_id
                                   and (au.is_active = false
                                        or (au.absent_until is not null and au.absent_until >= current_date))))
                        )
                        and not (? = false and pi.created_by = ? and psi.step_key not in ('DRAFT', 'POST')))
                       or (psi.status in ('DONE', 'REJECTED') and psi.completed_by = ?)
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
                   where cm.org_id = ?
                     and ((cm.status = 'IN_TRANSIT' and tp.holder_id = ?) or cm.received_by = ?)
                  union all
                  select bl.id, null::uuid, null::uuid, bp.name, 'BANK_LINE', bl.id, 'Rapprochement bancaire',
                         'Ligne bancaire à expliquer depuis plus de 90 jours', 'PENDING', null::text,
                         bl.op_date::timestamptz, null::timestamptz, true,
                         to_char(bl.op_date, 'DD/MM/YYYY') || ' — ' || bl.label, bl.amount, 'TODO'
                    from bank_line bl
                    join cash_pot bp on bp.id = bl.pot_id
                    left join cash_movement bm on bm.id = bl.movement_id
                   where bl.org_id = ? and (bl.status = 'UNMATCHED' or coalesce(bm.status, '') = 'VOID' or exists (select 1 from bank_line_part bx join cash_movement bv on bv.id = bx.movement_id where bx.bank_line_id = bl.id and bv.status = 'VOID'))
                     and bl.op_date < current_date - 90
                     and (? = true or exists (
                           select 1 from user_role ur3 join role_permission rp3 on rp3.role_id = ur3.role_id
                            where ur3.user_id = ? and rp3.permission_id = 'PERIOD_CLOSE'))
                  union all
                  select rl.id, null::uuid, null::uuid, rp.name, 'BANK_REVIEW', rl.id, 'Rapprochement bancaire',
                         'Opération créée depuis la banque à vérifier', 'PENDING', null::text,
                         rl.matched_at, null::timestamptz, false,
                         coalesce(rm.number || ' — ', '') || rl.label, rl.amount, 'TODO'
                    from bank_line rl
                    join cash_pot rp on rp.id = rl.pot_id
                    join cash_movement rm on rm.id = rl.movement_id
                   where rl.org_id = ? and rl.review_needed and rl.reviewed_at is null and rm.status <> 'VOID'
                     and rl.matched_by <> ?
                     and (? = true or exists (
                           select 1 from user_role ur4 join role_permission rp4 on rp4.role_id = ur4.role_id
                            where ur4.user_id = ? and rp4.permission_id = 'PERIOD_CLOSE'))
                  union all
                  select al.id, null::uuid, null::uuid, ap.name, 'BANK_APPROVAL', al.id, 'Rapprochement bancaire',
                         'Opération bancaire à valider (deuxième personne)', 'PENDING', null::text,
                         al.proposed_at, null::timestamptz, false,
                         to_char(al.op_date, 'DD/MM/YYYY') || ' — ' || coalesce(al.proposed_label, al.label), al.amount, 'TODO'
                    from bank_line al
                    join cash_pot ap on ap.id = al.pot_id
                   where al.org_id = ? and al.proposed_by is not null and al.status = 'UNMATCHED'
                     and al.proposed_by <> ?
                     and (? = true or exists (
                           select 1 from user_role ur5 join role_permission rp5 on rp5.role_id = ur5.role_id
                            where ur5.user_id = ? and rp5.permission_id = 'BANK_RECONCILE'))
                  union all
                  select sc.id, null::uuid, sp1.project_id, coalesce(sj.name, 'Bureau'), 'CASH_COUNT', sp1.id,
                         'Comptage de caisse', 'Comptage surprise à faire', 'PENDING', null::text,
                         sc.requested_at, null::timestamptz, sc.requested_at < now() - interval '2 days',
                         sp1.name || coalesce(' — ' || sc.request_note, ''), null::numeric, 'TODO'
                    from cash_count sc join cash_pot sp1 on sp1.id = sc.pot_id left join project sj on sj.id = sp1.project_id
                   where sc.org_id = ? and sc.status = 'REQUESTED' and sc.assigned_to = ?
                  union all
                  select dp.id, null::uuid, dp.project_id, coalesce(dj.name, 'Bureau'), 'CASH_COUNT', dp.id,
                         'Comptage de caisse', 'Compter ma caisse', 'PENDING', null::text, d.due_at, null::timestamptz,
                         d.due_at < now() - dp.count_every_days * interval '1 day', dp.name, null::numeric, 'TODO'
                    from cash_pot dp left join project dj on dj.id = dp.project_id
                    cross join lateral (
                      select greatest(dp.count_since, (select max(lc.counted_at) from cash_count lc
                                                        where lc.pot_id = dp.id and lc.status = 'COUNTED'))
                             + dp.count_every_days * interval '1 day' as due_at) d
                   where dp.org_id = ? and dp.holder_id = ? and dp.active and dp.count_every_days is not null
                     and d.due_at < now()
                  union all
                  select gc.id, null::uuid, gp.project_id, coalesce(gj.name, 'Bureau'), 'CASH_SIGN', gc.id,
                         'Comptage de caisse', case when gc.handover_to is not null and gc.handover_signed_at is null
                              then 'Signer la remise de caisse' else 'Signer le comptage de ma caisse' end,
                         'PENDING', null::text, gc.counted_at, null::timestamptz,
                         gc.counted_at < now() - interval '2 days', gc.number || ' — ' || gp.name, gc.counted_amount, 'TODO'
                    from cash_count gc join cash_pot gp on gp.id = gc.pot_id left join project gj on gj.id = gp.project_id
                   where gc.org_id = ? and gc.status = 'COUNTED'
                     and (gc.holder_id = ? and gc.counted_by <> gc.holder_id and gc.signed_at is null
                          or gc.handover_to = ? and gc.handover_signed_at is null)
                  union all
                  select eg.id, null::uuid, ep.project_id, coalesce(ej.name, 'Bureau'), 'CASH_GAP', eg.id,
                         'Écart de caisse', 'Écart à décider', 'PENDING', null::text, eg.created_at, null::timestamptz,
                         eg.created_at < now() - interval '7 days', ep.name, eg.amount, 'TODO'
                    from cash_gap eg join cash_pot ep on ep.id = eg.pot_id left join project ej on ej.id = ep.project_id
                   where eg.org_id = ? and eg.status = 'OPEN'
                     and (? = true or (exists (
                           select 1 from user_role ur6 join role_permission rp6 on rp6.role_id = ur6.role_id
                            where ur6.user_id = ? and rp6.permission_id = 'CASH_GAP_DECIDE')
                          and eg.holder_id is distinct from ?))
                  union all
                  select pr.id, null::uuid, null::uuid, 'Bureau', 'PARTY_RIB', pr.party_id, 'RIB d''un tiers',
                         'RIB à vérifier et à valider', 'PENDING', null::text, pr.proposed_at, null::timestamptz,
                         pr.proposed_at < now() - interval '2 days', rt.name, null::numeric, 'TODO'
                    from party_rib pr join party rt on rt.id = pr.party_id
                   where pr.org_id = ? and pr.status = 'PROPOSED'
                     and (? = true or (pr.proposed_by <> ? and exists (
                           select 1 from user_role ur7 join role_permission rp7 on rp7.role_id = ur7.role_id
                            where ur7.user_id = ? and rp7.permission_id = 'RIB_APPROVE')))
                  union all
                  select se.id, null::uuid, se.project_id, sj.name, 'SITE_ENTRY', se.id, 'Saisie de terrain',
                         case se.kind when 'RECEPTION' then 'Livraison à vérifier' when 'WORK' then 'Travaux à vérifier'
                                      else 'Bon de caisse à vérifier' end,
                         case se.status when 'PENDING' then 'PENDING' when 'ACCEPTED' then 'DONE' else 'REJECTED' end, null::text,
                         se.received_at, se.decided_at, se.status = 'PENDING' and se.received_at < now() - interval '2 days',
                         concat_ws(' — ', se.paper_ref, se.party_name, left(se.note, 80)), se.amount,
                         case when se.status = 'PENDING' then 'TODO' else 'DONE' end
                    from site_entry se join project sj on sj.id = se.project_id
                   where se.org_id = ? and (se.decided_by = ?
                                            or se.status = 'PENDING' and hydra_can_check_entry(se.project_id, se.kind, ?))
                  union all
                  select cr.id, null::uuid, cr.project_id, xj.name, 'CASH_TO_FIX', cr.id, 'Paiement refusé',
                         'Paiement refusé à corriger', 'PENDING', null::text, xp.updated_at, null::timestamptz, false, cr.label, cr.amount, 'TODO'
                    from cash_movement cr join project xj on xj.id = cr.project_id
                    cross join lateral (select i.status, i.created_by, i.updated_at from process_instance i
                                         where i.org_id = cr.org_id and i.subject_type = 'CASH_MOVEMENT' and i.subject_id = cr.id
                                         order by i.created_at desc limit 1) xp
                   where cr.org_id = ? and cr.status = 'DRAFT' and xp.status = 'REJECTED' and xp.created_by = ?
                     and xp.updated_at > now() - interval '30 days'
                     and not exists (select 1 from cash_movement nw
                                      where nw.org_id = cr.org_id and nw.created_by = xp.created_by and nw.movement_type = 'OUT'
                                        and nw.project_id = cr.project_id and nw.party_id is not distinct from cr.party_id
                                        and nw.created_at > xp.updated_at)
                  union all
                  select oo.id, null::uuid, oo.project_id, oj.name, 'ORDER_TO_FIX', oo.id, 'Commande refusée',
                         'Commande refusée à corriger', 'PENDING', null::text, op.updated_at, null::timestamptz, false,
                         coalesce(oo.reference, 'Bon de commande') || coalesce(' — ' || os.name, ''), null::numeric, 'TODO'
                    from purchase_order oo join project oj on oj.id = oo.project_id left join party os on os.id = oo.supplier_party_id
                    cross join lateral (select i.status, i.created_by, i.updated_at from process_instance i
                                         where i.org_id = oo.org_id and i.subject_type = 'PURCHASE_ORDER' and i.subject_id = oo.id
                                         order by i.created_at desc limit 1) op
                   where oo.org_id = ? and oo.status = 'DRAFT' and op.status = 'REJECTED' and op.created_by = ?
                )
                """;
    }
}
