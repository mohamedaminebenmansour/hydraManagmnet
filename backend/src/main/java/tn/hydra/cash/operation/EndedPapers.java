package tn.hydra.cash.operation;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.cash.operation.OperationPreview.Ask;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.user.AppUser;

import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

/**
 * T410 (docs/modules/letter/papiers.md DP9, DP10): before a supplier or a subcontractor is paid, his papers that ended. Which paper and since when, nothing else: who pays does not always read the papers.
 */
@Component
class EndedPapers {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    private static final Map<String, String> KINDS = Map.of("INSURANCE", "son assurance", "TAX", "son attestation fiscale", "SOCIAL", "son attestation CNSS", "APPROVAL", "son agrément", "MACHINE", "la visite de son engin", "PERMIT", "son autorisation", "OTHER", "un de ses papiers");

    private final JdbcTemplate jdbc;

    EndedPapers(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** Every paper still followed that ended before the day of the payment. Renewed = its new day is written on it (DP3), so an old one left here is really to renew. A paper of another chantier says nothing. */
    List<Found> found(AppUser me, Ask a) {
        if (a.partyId() == null) return List.of();
        LocalDate day = a.date() == null ? LocalDate.now(TUNIS) : a.date();
        List<String> ended = jdbc.query("""
                select d.kind, max(d.ends_on) as ends_on from dated_paper d join party p on p.id = ? and p.org_id = d.org_id
                 where d.org_id = ? and d.closed_at is null and d.ends_on < ?
                   and (d.party_id = p.id or d.party_id is null and hydra_same_name(d.who) = hydra_same_name(p.name))
                   and (d.project_id is null or d.project_id = hydra_cash_project(?, ?, null))
                 group by d.kind order by 2, 1
                """, (rs, i) -> KINDS.get(rs.getString(1)) + " (fin le " + rs.getDate(2).toLocalDate().format(DAY) + ")",
                a.partyId(), me.getOrgId(), Date.valueOf(day), a.projectId(), a.fromPotId());
        return ended.isEmpty() ? List.of() : List.of(new Found(Control.PAY_ENDED_PAPER, a.amount(), "Papier fini à renouveler : " + String.join(", ", ended) + "."));
    }
}
