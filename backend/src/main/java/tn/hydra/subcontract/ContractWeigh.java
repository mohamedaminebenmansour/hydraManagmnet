package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.Weighed;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T412 (docs/modules/market/egal.md): the contracts of the subcontractors of a chantier on the scales. The same figures as the page of each contract. */
@Component
public class ContractWeigh {

    /** Paid on this chantier to a subcontractor who has no contract there. */
    public record Loose(String name, BigDecimal amount) {}

    private final JdbcTemplate jdbc;
    private final SubcontractAccess access;
    private final AccountQuery query;
    private final SiteWorkQuery site;

    public ContractWeigh(JdbcTemplate jdbc, SubcontractAccess access, AccountQuery query, SiteWorkQuery site) {
        this.jdbc = jdbc;
        this.access = access;
        this.query = query;
        this.site = site;
    }

    public boolean reads(AppUser me, UUID projectId) { return access.may(me, projectId, SubcontractAccess.READ); }

    @Transactional(readOnly = true)
    public List<Weighed> of(AppUser me, UUID projectId, LocalDate end) {
        return query.standings(me).stream().filter(s -> s.head().projectId().equals(projectId)).map(s -> {
            SubcontractAccess.Header h = s.head();
            List<AccountQuery.Line> lines = query.lines(me, h.id());
            Map<UUID, SiteWorkQuery.Site> seen = site.of(me, h, lines, end);
            Map<UUID, BigDecimal> papers = new HashMap<>(), before = new HashMap<>();
            jdbc.query("""
                    select l.contract_line_id, sum(l.quantity), sum(l.quantity) filter (where a.opening) from sub_attachment_line l join sub_attachment a on a.id = l.attachment_id
                     where a.org_id = ? and a.contract_id = ? and a.status = 'VALIDATED' and a.archived_at is null and a.period_end <= ? group by 1
                    """, rs -> { papers.put(rs.getObject(1, UUID.class), rs.getBigDecimal(2)); before.put(rs.getObject(1, UUID.class), rs.getBigDecimal(3)); }, me.getOrgId(), h.id(), Date.valueOf(end));
            Account.Lines a = s.account();
            return new Weighed(h.id(), false, h.partyName(), h.reference(), draft(me, h), lines.stream().map(l -> {
                SiteWorkQuery.Site on = seen.getOrDefault(l.id(), SiteWorkQuery.NOTHING);
                return new Weighed.Line(l.designation(), l.unit(), on.done() == null ? before.get(l.id()) : on.done(), papers.getOrDefault(l.id(), BigDecimal.ZERO), on.unnamed(), l.unitPrice());
            }).toList(), List.of(), new Weighed.Money(a.due(), a.paid(), a.inCircuit(), a.advanceOpen(), a.left(), a.retention(), a.toDecide(), a.toDecideCount() + a.handed(), last(me, h)));
        }).toList();
    }

    /** A payment to a subcontractor on a chantier where he has no contract is in no account at all. */
    @Transactional(readOnly = true)
    public List<Loose> loose(AppUser me, UUID projectId) {
        return jdbc.query("""
                select t.name, sum(m.amount) from cash_movement m join party t on t.id = m.party_id
                 where m.org_id = ? and m.project_id = ? and t.type = 'SUB' and m.movement_type = 'OUT' and m.status = 'POSTED' and m.reverses_id is null
                   and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')
                   and not exists (select 1 from sub_contract c where c.org_id = m.org_id and c.party_id = m.party_id and c.project_id = m.project_id and c.archived_at is null)
                 group by t.name order by 2 desc
                """, (rs, n) -> new Loose(rs.getString(1), rs.getBigDecimal(2)), me.getOrgId(), projectId);
    }

    private Integer draft(AppUser me, SubcontractAccess.Header h) {
        return jdbc.queryForList("select number from sub_attachment where org_id = ? and contract_id = ? and status = 'DRAFT' and archived_at is null order by number desc limit 1", Integer.class, me.getOrgId(), h.id()).stream().findFirst().orElse(null);
    }

    private LocalDate last(AppUser me, SubcontractAccess.Header h) {
        return jdbc.queryForObject("select max(period_end) from sub_attachment where org_id = ? and contract_id = ? and status = 'VALIDATED' and archived_at is null", LocalDate.class, me.getOrgId(), h.id());
    }
}
