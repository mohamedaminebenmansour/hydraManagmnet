package tn.hydra.subaccess;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T384: the proposals with their lines, for him and for our foreman. */
@Component
public class ProposalQuery {

    /** kind: PEOPLE or MACHINE. hours: of each one; 0 with the reason idle. */
    public record Line(String kind, String name, BigDecimal count, BigDecimal hours, String idle) {}

    public record Proposal(UUID id, UUID projectId, UUID contractId, String firm, String kind, LocalDate day, Instant capturedAt, String category, String note, String status, String refuseCode, Instant decidedAt, UUID answerId, List<Line> lines) {

        public List<Line> people() { return lines.stream().filter(l -> "PEOPLE".equals(l.kind())).toList(); }

        public List<Line> machines() { return lines.stream().filter(l -> "MACHINE".equals(l.kind())).toList(); }
    }

    private final JdbcTemplate jdbc;

    public ProposalQuery(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** CS18: what still waits for our foreman on these chantiers. Older than seven days, it is no longer asked. */
    public List<Proposal> waiting(UUID org, Collection<UUID> projects) {
        return read("p.org_id = ? and p.status = 'PENDING' and p.day >= (now() at time zone 'Africa/Tunis')::date - ? and p.project_id = any (?) order by p.day, p.captured_at, p.id", org, SubProposals.DAYS, projects.toArray(UUID[]::new));
    }

    /** With a lock: two foremen cannot answer together. */
    public Proposal toAnswer(UUID org, UUID id) {
        if (jdbc.queryForList("select id from sub_proposal where id = ? and org_id = ? for update", UUID.class, id, org).isEmpty()) return null;
        return read("p.id = ? and p.org_id = ?", id, org).getFirst();
    }

    /** CS17: three reasons, never a text: he reads no word about a person. */
    public static String reason(String code) {
        return code == null ? null : switch (code) {
            case "COUNT" -> "Le nombre n'est pas juste";
            case "ABSENT" -> "Pas vu sur le chantier";
            case "KNOWN" -> "Déjà dit au bureau";
            case "REPLACED" -> "Remplacé par votre nouvel envoi";
            case "SILENT" -> "Personne n'a répondu. Voyez avec le chef de chantier";
            default -> null;
        };
    }

    List<Proposal> read(String where, Object... args) {
        List<Proposal> out = jdbc.query("select p.id, p.project_id, p.contract_id, t.name, p.kind, p.day, p.captured_at, p.category, p.note, p.status, p.refuse_code, p.decided_at, p.answer_id from sub_proposal p join sub_contract c on c.id = p.contract_id join party t on t.id = c.party_id where " + where,
                (rs, i) -> new Proposal(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), rs.getObject(6, LocalDate.class), rs.getTimestamp(7).toInstant(), rs.getString(8), rs.getString(9),
                        rs.getString(10), rs.getString(11), instant(rs.getTimestamp(12)), rs.getObject(13, UUID.class), new ArrayList<>()), args);
        if (out.isEmpty()) return out;
        Map<UUID, Proposal> by = new HashMap<>();
        out.forEach(p -> by.put(p.id(), p));
        jdbc.query("select proposal_id, kind, name, quantity, hours, idle_reason from sub_proposal_line where proposal_id = any (?) order by proposal_id, position",
                rs -> { by.get(rs.getObject(1, UUID.class)).lines().add(new Line(rs.getString(2), rs.getString(3), rs.getBigDecimal(4), rs.getBigDecimal(5), rs.getString(6))); }, (Object) by.keySet().toArray(UUID[]::new));
        return out;
    }

    private static Instant instant(Timestamp t) { return t == null ? null : t.toInstant(); }
}
