package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.user.AppUser;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * T24b (spec ST15): what waits for the person who validates, for the home page « À faire ». Only the contracts of the chantiers where
 * this person has `SUBCONTRACT_VALIDATE`. target: the contract when all the work is on one contract (one click to it), else null.
 */
@Service
public class SubcontractHome {

    public record Todo(String code, long count, LocalDate oldest, UUID target) {}

    private final JdbcTemplate jdbc;
    private final MaterialClock clock;
    private final ContractReady ready;

    public SubcontractHome(JdbcTemplate jdbc, MaterialClock clock, ContractReady ready) {
        this.ready = ready;
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<Todo> todo(AppUser me) {
        boolean owner = Boolean.TRUE.equals(me.getIsOwner());
        Todo drafts = jdbc.queryForObject("""
                select count(*), min(a.period_end), case when count(distinct a.contract_id) = 1 then min(a.contract_id::text) end
                  from sub_attachment a join sub_contract c on c.id = a.contract_id and c.archived_at is null
                 where a.org_id = ? and a.status = 'DRAFT' and a.archived_at is null
                   and (? or hydra_sees_project(c.project_id, ?, 'SUBCONTRACT_VALIDATE'))
                """, (rs, n) -> todo("SUB_ATTACHMENT", rs.getLong(1), rs.getDate(2), rs.getString(3)), me.getOrgId(), owner, me.getId());
        // ST7, ST14 and ST16: a deduction « à décider », or a stock exit given to the subcontractor / a payment made for him / a machine lent to him (T168), not linked yet.
        Todo decide = jdbc.queryForObject("""
                select count(*), min(w.day), case when count(distinct w.contract_id) = 1 then min(w.contract_id::text) end
                  from (select x.contract_id, coalesce(sm.move_date, m.movement_date, x.lent_day) as day
                          from sub_charge x left join stock_move sm on sm.id = x.stock_move_id left join cash_movement m on m.id = x.movement_id
                         where x.org_id = ? and x.archived_at is null and x.decision = 'ASK' and not exists (select 1 from sub_dispute d where d.charge_id = x.id and d.status = 'OPEN')
                        union all
                        select c.id, g.move_date
                          from sub_contract c join sub_handed g on g.org_id = c.org_id and g.party_id = c.party_id and g.project_id = c.project_id
                         where c.org_id = ? and c.archived_at is null and not hydra_sub_covered(c.id, g.move_date, g.created_at)
                           and not exists (select 1 from sub_charge y where y.stock_move_id = g.move_id and y.archived_at is null)
                        union all
                        select c.id, m.movement_date
                          from sub_contract c join cash_movement m on m.org_id = c.org_id and m.for_party_id = c.party_id and m.project_id = c.project_id
                                                                  and m.movement_type = 'OUT' and m.status = 'POSTED' and m.reverses_id is null
                         where c.org_id = ? and c.archived_at is null and not hydra_sub_covered(c.id, m.movement_date, coalesce(m.posted_at, m.created_at))
                           and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')
                           and not exists (select 1 from sub_charge y where y.movement_id = m.id and y.archived_at is null)
                        union all
                        select s.contract_id, s.day from sub_lent_open s where s.org_id = ?) w
                  join sub_contract c on c.id = w.contract_id and c.archived_at is null
                 where (? or hydra_sees_project(c.project_id, ?, 'SUBCONTRACT_VALIDATE'))
                """, (rs, n) -> todo("SUB_DECIDE", rs.getLong(1), rs.getDate(2), rs.getString(3)), me.getOrgId(), me.getOrgId(), me.getOrgId(), me.getOrgId(), owner,
                me.getId());
        // T155: a validated invoice nobody classed (the debt is then said twice), or one that came before its attachement.
        Todo invoices = jdbc.queryForObject("""
                select count(*), min(f.invoice_date), case when count(distinct c.id) = 1 then min(c.id::text) end
                  from facture f join sub_contract c on c.org_id = f.org_id and c.party_id = f.supplier_party_id and c.project_id = f.project_id and c.archived_at is null
                 where f.org_id = ? and f.status = 'VALIDATED' and f.bc_id is null and f.bl_id is null and not f.sub_other
                   and (f.sub_contract_id is null
                        or not exists (select 1 from facture_situation s where s.facture_id = f.id)
                           and exists (select 1 from sub_attachment a where a.contract_id = c.id and a.status = 'VALIDATED' and not a.opening and a.archived_at is null
                                          and not exists (select 1 from facture_situation s join facture g on g.id = s.facture_id and g.status <> 'CANCELLED' where s.attachment_id = a.id)))
                   and (? or hydra_sees_project(c.project_id, ?, 'SUBCONTRACT_VALIDATE'))
                """, (rs, n) -> todo("SUB_INVOICE", rs.getLong(1), rs.getDate(2), rs.getString(3)), me.getOrgId(), owner, me.getId());
        // T169: a line he contests waits for the person who decides.
        Todo contested = jdbc.queryForObject("""
                select count(*), min(d.created_at)::date, case when count(distinct d.contract_id) = 1 then min(d.contract_id::text) end
                  from sub_dispute d join sub_contract c on c.id = d.contract_id and c.archived_at is null
                 where d.org_id = ? and d.status = 'OPEN' and (? or hydra_sees_project(c.project_id, ?, 'SUBCONTRACT_VALIDATE'))
                """, (rs, n) -> todo("SUB_CONTESTED", rs.getLong(1), rs.getDate(2), rs.getString(3)), me.getOrgId(), owner, me.getId());
        // T177, T178: days that a person asked to add to a contract, and days that we were late, not decided yet.
        List<UUID> asked = new java.util.ArrayList<>();
        List<LocalDate> since = new java.util.ArrayList<>();
        jdbc.query("""
                select d.contract_id, d.first_day from sub_day_added d join sub_contract c on c.id = d.contract_id and c.archived_at is null
                 where d.org_id = ? and d.status = 'ASKED' and (? or hydra_sees_project(c.project_id, ?, 'SUBCONTRACT_VALIDATE'))
                """, rs -> { asked.add(rs.getObject(1, UUID.class)); since.add(rs.getDate(2).toLocalDate()); }, me.getOrgId(), owner, me.getId());
        for (MaterialClock.Wait w : clock.toDecide(me.getOrgId(), me.getId(), owner)) { asked.add(w.contractId()); since.add(w.first()); }
        Todo days = new Todo("SUB_DAYS", asked.size(), since.stream().min(LocalDate::compareTo).orElse(null), asked.stream().distinct().count() == 1 ? asked.getFirst() : null);
        // T42 (MB5): he starts soon or works already, and something is missing.
        List<ContractReady.Soon> soon = ready.soon(me, owner);
        Todo starts = new Todo("SUB_START", soon.size(), soon.isEmpty() ? null : soon.getFirst().day(), soon.size() == 1 ? soon.getFirst().contractId() : null);
        return java.util.stream.Stream.of(starts, drafts, contested, decide, days, invoices).filter(t -> t.count() > 0).toList();
    }

    private static Todo todo(String code, long count, java.sql.Date oldest, String target) {
        return new Todo(code, count, oldest == null ? null : oldest.toLocalDate(), target == null ? null : UUID.fromString(target));
    }
}
