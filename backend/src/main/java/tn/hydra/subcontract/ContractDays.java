package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.subcontract.ContractClock.Clock;
import tn.hydra.subcontract.ContractClock.Range;
import tn.hydra.subcontract.ContractFacts.Fact;
import tn.hydra.subcontract.ContractFacts.Kind;
import tn.hydra.subcontract.SubcontractAccess.Header;

import java.sql.Date;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T177 (contrat-faits.md CF9): where a signed contract is in its days. Read by the tab « Contrat », the head of the page and the relevé. */
@Component
class ContractDays {

    /** status: ASKED, ACCEPTED or REFUSED. days: of this line alone; two lines may hold the same day, which counts once. */
    public record Added(UUID id, LocalDate first, LocalDate last, long days, String cause, String note, String status, String decision, String decidedBy, OffsetDateTime decidedAt, String by) {}

    /** clock null: sentence says what is missing. */
    record State(Clock clock, String sentence) {}

    private final JdbcTemplate jdbc;

    ContractDays(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    List<Added> added(UUID orgId, UUID contractId) {
        return jdbc.query("""
                select d.id, d.first_day, d.last_day, d.cause, d.note, d.status, d.decision, coalesce(k.full_name, k.email), d.decided_at, coalesce(u.full_name, u.email)
                  from sub_day_added d join app_user u on u.id = d.created_by left join app_user k on k.id = d.decided_by
                 where d.org_id = ? and d.contract_id = ? order by d.first_day, d.created_at
                """, (rs, n) -> {
            LocalDate first = rs.getDate(2).toLocalDate(), last = rs.getDate(3).toLocalDate();
            return new Added(rs.getObject(1, UUID.class), first, last, java.time.temporal.ChronoUnit.DAYS.between(first, last) + 1, rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7),
                    rs.getString(8), rs.getObject(9, OffsetDateTime.class), rs.getString(10));
        }, orgId, contractId);
    }

    LocalDate order(UUID contractId) {
        return jdbc.query("select start_order_on from sub_contract_check where contract_id = ?", (rs, n) -> new Date[] {rs.getDate(1)}, contractId).stream()
                .map(d -> SubcontractAccess.day(d[0])).filter(java.util.Objects::nonNull).findFirst().orElse(null);
    }

    /** Null: the contract says nothing about its days, so nothing is said. */
    State state(Header h, Map<Kind, Fact> counting, LocalDate order, List<Added> added, LocalDate today) {
        Fact start = counting.get(Kind.START), days = counting.get(Kind.DAYS);
        if (start == null && days == null) return null;
        if (start == null) return new State(null, "Délai de " + FactWords.days(days.days()) + ", mais le contrat ne dit pas quand il commence.");
        LocalDate from = start.chose("ORDER") ? order : start.day();
        if (days == null) return new State(null, (from == null ? "Il commence à l'ordre de commencer" : "Début le " + SubcontractWords.day(from)) + ", mais le contrat ne dit pas combien de jours il a.");
        if (from == null) return new State(null, "Délai de " + FactWords.days(days.days()) + " à partir de l'ordre de commencer, pas encore noté.");
        List<Range> plus = added.stream().filter(a -> "ACCEPTED".equals(a.status())).map(a -> new Range(a.first(), a.last())).toList();
        Clock c = ContractClock.read(from, days.days(), plus, h.receivedOn(), today);
        String end = SubcontractWords.day(c.end()) + (c.added() == 0 ? "" : " (" + FactWords.days(c.added()) + (c.added() == 1 ? " ajouté" : " ajoutés") + ")");
        String said = c.finished() ? "Reçu le " + SubcontractWords.day(h.receivedOn()) + ", " + (c.late() > 0 ? FactWords.days(c.late()) + " après la fin prévue le " + end : "à temps, fin prévue le " + end)
                : from.isAfter(today) ? "Commence le " + SubcontractWords.day(from) + ", fin prévue le " + end
                : c.late() > 0 ? FactWords.capital(FactWords.days(c.late())) + " de retard, fin prévue le " + end
                : "Fin prévue le " + end + (c.left() == 0 ? ", c'est aujourd'hui" : ", reste " + FactWords.days(c.left()));
        return new State(c, said + ".");
    }
}
