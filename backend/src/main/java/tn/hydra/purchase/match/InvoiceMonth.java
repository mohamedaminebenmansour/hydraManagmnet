package tn.hydra.purchase.match;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.guard.ControlGate.Point;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

/**
 * T124 (D253): the invoice of a supplier dated in a closed month. The close protects the money, not the invoices: one may arrive late and be right, so the
 * company chooses what happens (« Entreprise », tab « Contrôles »). Said while the invoice is typed, again before the validation, and kept with the reason.
 */
@Component
public class InvoiceMonth {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private record Paper(UUID project, LocalDate day, BigDecimal ttc) {}

    private final JdbcTemplate jdbc;
    private final ControlGate gate;

    InvoiceMonth(JdbcTemplate jdbc, ControlGate gate) {
        this.jdbc = jdbc;
        this.gate = gate;
    }

    /** While it is typed: the chantier and the date are enough. */
    List<Point> typed(AppUser me, UUID project, LocalDate day, BigDecimal ttc) { return gate.points(me.getOrgId(), found(me, new Paper(project, day, ttc))); }

    /** Only a draft: a validated invoice already said it. */
    List<Point> before(AppUser me, UUID factureId) { return gate.points(me.getOrgId(), found(me, draft(me, factureId))); }

    /** Inside the validation: refused, a reason needed, or recorded. */
    void pass(AppUser me, UUID factureId, String reason) {
        Paper p = draft(me, factureId);
        if (p != null) gate.pass(me, "facture", factureId, p.project(), found(me, p), reason);
    }

    private Paper draft(AppUser me, UUID factureId) {
        return jdbc.query("select project_id, invoice_date, amount_ttc from facture where id = ? and org_id = ? and status = 'DRAFT'",
                (rs, i) -> new Paper(rs.getObject(1, UUID.class), rs.getObject(2, LocalDate.class), rs.getBigDecimal(3)), factureId, me.getOrgId()).stream().findFirst().orElse(null);
    }

    private List<Found> found(AppUser me, Paper p) {
        if (p == null || p.day() == null || !Boolean.TRUE.equals(jdbc.queryForObject("select hydra_month_closed(?, ?, ?)", Boolean.class, me.getOrgId(), p.project(), p.day()))) return List.of();
        return List.of(new Found(Control.INVOICE_CLOSED_MONTH, p.ttc(), "La facture est datée du " + p.day().format(DAY)
                + ", et ce mois est clôturé. Vérifiez la date sur le papier. Si elle est juste, la dépense s'ajoute à un mois déjà clôturé."));
    }
}
