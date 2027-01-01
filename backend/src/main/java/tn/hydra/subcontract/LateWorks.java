package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.NotedEntry;
import tn.hydra.user.AppUser;

import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** T191 (docs/modules/letter/relancer.md RL4): the subcontractors who did not start on the day of their contract, or who stopped. Only what the site already sends; it is asked nothing. */
@Service
public class LateWorks {

    /** started: he worked before; since is then the last day of work, else the day he had to start. careful: what could turn against us. */
    public record Late(UUID contractId, String reference, boolean started, LocalDate since, UUID projectId, String projectName, UUID partyId, List<String> careful) {}

    private record Row(UUID id, String reference, LocalDate start, LocalDate last, UUID projectId, String projectName, UUID partyId, long waiting) {}

    private final JdbcTemplate jdbc;
    private final MaterialClock clock;

    LateWorks(JdbcTemplate jdbc, MaterialClock clock) {
        this.jdbc = jdbc;
        this.clock = clock;
    }

    @Transactional(readOnly = true)
    public List<Late> of(AppUser me, UUID contractId, int silentDays, LocalDate today) {
        boolean owner = Boolean.TRUE.equals(me.getIsOwner());
        Date day = Date.valueOf(today);
        // Never while the chantier is stopped, nor when his work is received. A contract the site never names and that has an attachement is not known to have stopped.
        List<Row> rows = jdbc.query("""
                select c.id, coalesce(c.reference, c.title, 'sans numéro'), d.day, w.day, p.id, p.name, c.party_id,
                       (select count(*) from site_entry e where e.org_id = c.org_id and e.project_id = c.project_id and e.kind = 'WORK' and """ + NotedEntry.waits("e") + """
                       )
                  from sub_contract c join project p on p.id = c.project_id
                  left join sub_contract_check k on k.contract_id = c.id
                  left join lateral (select case when f.choice = 'ORDER' then k.start_order_on else f.day end as day from sub_contract_fact f
                                      where f.contract_id = c.id and f.kind = 'START' and f.answer <> 'NOTHING' and (f.from_on is null or f.from_on <= ?)
                                        and not exists (select 1 from sub_contract_fact x where x.corrects_id = f.id) order by f.from_on desc nulls last, f.typed_at desc limit 1) d on true
                  left join lateral (select max((x.captured_at at time zone 'Africa/Tunis')::date) as day from site_work_done x where x.org_id = c.org_id and x.contract_id = c.id) w on true
                 where c.org_id = ? and c.archived_at is null and c.received_on is null and (?::uuid is null or c.id = ?)
                   and (w.day is not null and w.day < ?::date - ? or w.day is null and d.day < ? and not exists (select 1 from sub_attachment a where a.contract_id = c.id and a.status = 'VALIDATED' and a.archived_at is null))
                   and not exists (select 1 from mkt_stop s where s.org_id = c.org_id and s.project_id = c.project_id and s.cancelled_at is null and s.started_on <= ? and (s.ended_on is null or s.ended_on >= ?))
                   and (? or hydra_has_permission(?, 'SUBCONTRACT_READ') and hydra_sees_project(c.project_id, ?, 'SUBCONTRACT_READ')) order by coalesce(w.day, d.day), c.id
                """, (rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), day(rs.getDate(3)), day(rs.getDate(4)), rs.getObject(5, UUID.class), rs.getString(6), rs.getObject(7, UUID.class), rs.getLong(8)),
                day, me.getOrgId(), contractId, contractId, day, silentDays, day, day, day, owner, me.getId(), me.getId());
        List<Late> out = new ArrayList<>();
        for (Row r : rows) {
            List<String> careful = new ArrayList<>();
            clock.ofContract(me.getOrgId(), r.id()).stream().filter(w -> w.state() == MaterialClock.State.OVERDUE)
                    .forEach(w -> careful.add("Nous devions lui apporter « " + w.what() + " » avant le " + SubcontractWords.day(w.due()) + " : il peut répondre qu'il nous attend."));
            // The contract is chosen when the work is checked: before, nobody knows whose work it is.
            if (r.waiting() > 0) careful.add((r.waiting() == 1 ? "Un travail saisi sur ce chantier attend sa vérification" : r.waiting() + " travaux saisis sur ce chantier attendent leur vérification") + " : il a peut-être travaillé.");
            out.add(new Late(r.id(), r.reference(), r.last() != null, r.last() != null ? r.last() : r.start(), r.projectId(), r.projectName(), r.partyId(), careful));
        }
        return out;
    }

    private static LocalDate day(Date d) { return d == null ? null : d.toLocalDate(); }
}
