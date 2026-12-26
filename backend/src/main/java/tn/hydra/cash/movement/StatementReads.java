package tn.hydra.cash.movement;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.cash.CashService.StatementLine;
import tn.hydra.cash.ledger.MoneySight;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The statement of an account and the export of movements (T14). Writes nothing.
 */
@Service
public class StatementReads {

    private final JdbcTemplate jdbc;
    private final CashAccess cashAccess;
    private final CashAccounts cashAccounts;

    public StatementReads(JdbcTemplate jdbc, CashAccess cashAccess, CashAccounts cashAccounts) {
        this.jdbc = jdbc;
        this.cashAccess = cashAccess;
        this.cashAccounts = cashAccounts;
    }

    /**
     * GET /api/cash/pots/{potId}/statement?from=&to=&projectId=
     *
     * <p>Returns the "état de caisse" for a single pot — ordered lines that
     * match what an Excel caisse sheet shows. POSTED rows always; DRAFT +
     * PENDING (DRAFT with linked in-progress process) included with their
     * status so the caisse sees pending lines alongside posted ones.
     *
     * <p>Access: caller must be able to read the pot (owner OR PERM_CASH_READ
     * + project membership if PROJECT pot). Reuses {@link #getPot} for the
     * access check so it stays consistent with the rest of the cash domain.
     */
    public List<StatementLine> getPotStatement(Authentication auth, UUID potId,
                                                LocalDate from, LocalDate to, UUID projectId) {
        AppUser me = cashAccess.currentUser(auth);
        // getPot validates: pot in caller's org + project access if PROJECT pot
        cashAccounts.getPot(auth, potId);

        List<Object> args = new ArrayList<>();
        args.add(me.getOrgId());
        StringBuilder sql = new StringBuilder("""
                select m.id, m.movement_date, m.voucher_no,
                       m.party_id,    py.name  as party_name,
                       m.nature, m.label, m.movement_type,
                       m.payment_mode, m.payment_ref, m.invoice_ref,
                       m.amount, m.currency, m.status,
                       m.project_id,  p.name   as project_name,
                       m.process_instance_id, m.to_pot_id
                from cash_movement m
                left join party   py on py.id  = m.party_id
                left join project p  on p.id   = m.project_id
                where m.org_id = ?
                  and (m.from_pot_id = ? or m.to_pot_id = ?)
                """);
        args.add(potId);
        args.add(potId);

        if (projectId != null) {
            sql.append(" and m.project_id = ?");
            args.add(projectId);
        }
        if (from != null) {
            sql.append(" and m.movement_date >= ?");
            args.add(Date.valueOf(from));
        }
        if (to != null) {
            sql.append(" and m.movement_date <= ?");
            args.add(Date.valueOf(to));
        }
        // Order: chronological by movement_date, then by created_at (stable
        // tie-break so multiple lines on the same date keep their entry order).
        sql.append(" and ").append(MoneySight.sql("m.project_id", "m"));
        args.addAll(MoneySight.args(me));
        sql.append(" order by m.movement_date asc, m.created_at asc");

        return jdbc.queryForList(sql.toString(), args.toArray())
                .stream()
                .map(StatementReads::toStatementLine)
                .toList();
    }

    /**
     * GET /api/cash/movements/export?from=&to=&potId=&projectId=&status=
     *
     * <p>Same shape + ordering as {@link #getPotStatement} but org-wide
     * (potId optional). Designed for the monthly cabinet/comptable export —
     * the controller serializes the rows as JSON (default) or CSV (when the
     * caller sends {@code Accept: text/csv}).
     *
     * <p>{@code status} filter accepts the raw codes: DRAFT, POSTED, VOID.
     * The frontend maps PENDING → filter on (status=DRAFT + process_instance_id
     * not null) client-side; we don't add a PENDING pseudo-status server-side
     * because it would diverge from the DB column vocabulary.
     */
    public List<StatementLine> exportMovements(Authentication auth,
                                                LocalDate from, LocalDate to,
                                                UUID potId, UUID projectId, String status) {
        AppUser me = cashAccess.currentUser(auth);
        if (projectId != null) cashAccess.requireProjectAccess(me, projectId);

        List<Object> args = new ArrayList<>();
        args.add(me.getOrgId());
        StringBuilder sql = new StringBuilder("""
                select m.id, m.movement_date, m.voucher_no,
                       m.party_id,    py.name  as party_name,
                       m.nature, m.label, m.movement_type,
                       m.payment_mode, m.payment_ref, m.invoice_ref,
                       m.amount, m.currency, m.status,
                       m.project_id,  p.name   as project_name,
                       m.process_instance_id, m.to_pot_id
                from cash_movement m
                left join party   py on py.id  = m.party_id
                left join project p  on p.id   = m.project_id
                where m.org_id = ?
                """);

        if (potId != null) {
            sql.append(" and (m.from_pot_id = ? or m.to_pot_id = ?)");
            args.add(potId); args.add(potId);
        }
        if (projectId != null) {
            sql.append(" and m.project_id = ?");
            args.add(projectId);
        }
        if (status != null && !status.isBlank()) {
            sql.append(" and m.status = ?");
            args.add(status.trim().toUpperCase());
        }
        if (from != null) {
            sql.append(" and m.movement_date >= ?");
            args.add(Date.valueOf(from));
        }
        if (to != null) {
            sql.append(" and m.movement_date <= ?");
            args.add(Date.valueOf(to));
        }
        sql.append(" and ").append(MoneySight.sql("m.project_id", "m"));
        args.addAll(MoneySight.args(me));
        sql.append(" order by m.movement_date asc, m.created_at asc");

        return jdbc.queryForList(sql.toString(), args.toArray())
                .stream()
                .map(StatementReads::toStatementLine)
                .toList();
    }

    /** Mapper for StatementLine — joins resolved as columns in the SELECT. */
    private static StatementLine toStatementLine(Map<String, Object> row) {
        Object dateObj = row.get("movement_date");
        LocalDate movementDate = dateObj == null ? null
                : (dateObj instanceof Date d ? d.toLocalDate()
                    : LocalDate.parse(dateObj.toString()));
        return new StatementLine(
                (UUID) row.get("id"),
                movementDate,
                (String) row.get("voucher_no"),
                (UUID) row.get("party_id"),
                (String) row.get("party_name"),
                (String) row.get("nature"),
                (String) row.get("label"),
                (String) row.get("movement_type"),
                (String) row.get("payment_mode"),
                (String) row.get("payment_ref"),
                (String) row.get("invoice_ref"),
                (BigDecimal) row.get("amount"),
                (String) row.get("currency"),
                (String) row.get("status"),
                (UUID) row.get("project_id"),
                (String) row.get("project_name"),
                (UUID) row.get("process_instance_id"),
                (UUID) row.get("to_pot_id")
        );
    }
}
