package tn.hydra.cash;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.subcontract.AccountQuery;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** What was paid to one third party, and what it paid us (T126). A cancelled operation and its reversal count on no side. */
@Service
public class PartyMoneyQuery {

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final AccountQuery accounts;

    public PartyMoneyQuery(JdbcTemplate jdbc, AppUserRepository users, AccountQuery accounts) {
        this.accounts = accounts;
        this.jdbc = jdbc;
        this.users = users;
    }

    /**
     * Fiche tiers — money summary for one party.
     *
     * <p>Mirrors what the owner sees when opening a sous-traitant / fournisseur
     * in the caisse UI: how much has been paid to them total (sum of POSTED
     * OUT movements), how many movements, the last payment date, and a short
     * list of recent movements (deep-linkable to the movement detail view).
     *
     * <p>Single round-trip: one COUNT + SUM + MAX query, then one paginated
     * SELECT for the recent list. No client-side N+1.
     */
    public record CashSummary(
            UUID partyId,
            String partyName,
            String partyType,
            BigDecimal totalPaid,       // sum OUT POSTED amount (what the company actually paid)
            BigDecimal withheld,        // tax kept for the State on these payments: owed to the State, not paid to this party
            int movementCount,          // count of OUT POSTED movements
            LocalDate lastMovementDate, // max(movement_date) among OUT POSTED
            List<CashSummaryLine> recent, // last 10 POSTED OUT movements, ordered desc
            BigDecimal received,        // sum IN POSTED amount
            int receiptCount,
            LocalDate lastReceiptDate,
            boolean receives,           // a client contract or a receipt: the page shows what it paid us, and « Encaisser »
            boolean pays,               // a supplier, a subcontractor, somebody we paid, or nobody known as a client: « Payer ce tiers »
            BigDecimal left             // T431: what is left due to him on his contracts, as on his account; null without a contract this person may read
    ) {}

    /** One line of the recent-movements list inside {@link CashSummary}. */
    public record CashSummaryLine(
            UUID id,
            LocalDate movementDate,
            BigDecimal amount,
            String movementType,
            String status,
            String paymentMode,
            String voucherNo,
            String label,
            UUID projectId,
            String projectName,
            UUID potId,
            String potName
    ) {}

    // ══════════════════════════════════════════════════════════════
    //  CASH SUMMARY — fiche tiers (TASK 2)
    //  Total paid (POSTED OUT) + count + last date + recent movements.
    //  All in 2 queries (1 aggregate + 1 list) — no client-side N+1.
    // ══════════════════════════════════════════════════════════════

    /**
     * GET /api/parties/{id}/cash-summary?projectId=optional
     *
     * <p>"Fiche tiers" — the money side of a sous-traitant / fournisseur:
     * <ul>
     *   <li>{@code totalPaid} — SUM(POSTED OUT amount) for this party
     *       (the money the company actually handed out); a payment that was reversed does not count (T108);</li>
     *   <li>{@code withheld} — the tax kept for the State on these payments;</li>
     *   <li>{@code movementCount} — how many POSTED OUT movements to this party;</li>
     *   <li>{@code lastMovementDate} — most recent POSTED OUT date (when did we
     *       last pay them);</li>
     *   <li>{@code received}, {@code receiptCount}, {@code lastReceiptDate} — the same for the money it paid us (T126);</li>
     *   <li>{@code receives}, {@code pays} — which side the page shows; a client that is also a supplier has both;</li>
     *   <li>{@code recent} — last 10 POSTED OUT movements, deep-linkable to the
     *       movement detail view.</li>
     * </ul>
     *
     * <p>Optional {@code projectId} scopes the summary to a single project
     * (useful when a sous-traitant works on several chantiers).
     *
     * <p>Access: caller must own the party (party.org_id == caller.org_id).
     * Reads are gated by PERM_CASH_READ at the controller level (same as the
     * rest of the cash domain).
     */
    public CashSummary cashSummary(Authentication auth, UUID partyId, UUID projectId) {
        AppUser me = currentUser(auth);

        // (1) Aggregate query — COUNT + SUM + MAX in one round-trip
        String aggSql = """
                select py.id   as party_id,
                       py.name as party_name,
                       py.type as party_type,
                       coalesce(sum(m.amount), 0) as total_paid, count(m.id) as movement_count, max(m.movement_date) as last_date,
                       coalesce(sum(w.amount), 0) as withheld,
                       i.received, i.receipts, i.last_receipt, i.receipts > 0 or c.client as receives,
                       py.is_supplier or py.is_sub or count(m.id) > 0 or not (i.receipts > 0 or c.client) as pays
                from party py
                cross join lateral (
                     select coalesce(sum(r.amount), 0) as received, count(*) as receipts, max(r.movement_date) as last_receipt
                       from cash_movement r
                      where r.party_id = py.id and r.org_id = py.org_id and r.status = 'POSTED' and r.movement_type = 'IN' and r.reverses_id is null
                        and not exists (select 1 from cash_movement b where b.reverses_id = r.id)
                        and hydra_sees_money(r.project_id, r.from_pot_id, r.to_pot_id, r.created_by, ?)
                        and (?::uuid is null or r.project_id = ?::uuid)) i
                cross join lateral (
                     select exists (select 1 from mkt_market k where k.party_id = py.id and k.org_id = py.org_id and k.archived_at is null
                        and hydra_sees_project(k.project_id, ?, 'CASH_READ') and (?::uuid is null or k.project_id = ?::uuid)) as client) c
                left join cash_movement m on m.party_id = py.id and m.org_id = py.org_id and m.status = 'POSTED' and m.movement_type = 'OUT' and m.reverses_id is null
                     and not exists (select 1 from cash_movement r where r.reverses_id = m.id)
                     and hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?)
                     and (?::uuid is null or m.project_id = ?::uuid)
                left join payment_withholding w on w.movement_id = m.id
                where py.id = ? and py.org_id = ?
                group by py.id, py.name, py.type, py.is_supplier, py.is_sub, i.received, i.receipts, i.last_receipt, c.client
                """;
        List<Object> aggArgs = new ArrayList<>();
        for (int side = 0; side < 3; side++) { // received, contract, paid: the same person and the same chantier
            aggArgs.add(me.getId());
            aggArgs.add(projectId);
            aggArgs.add(projectId);
        }
        aggArgs.add(partyId);
        aggArgs.add(me.getOrgId());

        Map<String, Object> agg;
        try {
            agg = jdbc.queryForMap(aggSql, aggArgs.toArray());
        } catch (org.springframework.dao.EmptyResultDataAccessException e) {
            throw new ResourceNotFoundException("PARTY_NOT_FOUND", "Tiers introuvable");
        }

        BigDecimal totalPaid = agg.get("total_paid") == null ? BigDecimal.ZERO
                : (BigDecimal) agg.get("total_paid");
        // count() returns Long in PostgreSQL via JDBC; cast safely
        int movementCount = ((Number) agg.get("movement_count")).intValue();

        // (2) Recent list — last 10 POSTED OUT movements, JOINed with project + pot names
        //     (single query; no per-row lookup)
        StringBuilder recentSql = new StringBuilder("""
                select m.id, m.movement_date, m.amount, m.movement_type, m.status,
                       m.payment_mode, m.voucher_no, m.label,
                       m.project_id, p.name as project_name,
                       m.from_pot_id as pot_id, fp.name as pot_name
                from cash_movement m
                left join project  p  on p.id  = m.project_id
                left join cash_pot fp on fp.id = m.from_pot_id
                where m.party_id = ? and m.org_id = ?
                  and m.movement_type = 'OUT' and m.status = 'POSTED' and m.reverses_id is null and not exists (select 1 from cash_movement r where r.reverses_id = m.id)
                  and hydra_sees_money(m.project_id, m.from_pot_id, m.to_pot_id, m.created_by, ?)
                """);
        List<Object> recentArgs = new ArrayList<>();
        recentArgs.add(partyId);
        recentArgs.add(me.getOrgId());
        recentArgs.add(me.getId());
        if (projectId != null) {
            recentSql.append(" and m.project_id = ?");
            recentArgs.add(projectId);
        }
        recentSql.append(" order by m.movement_date desc, m.created_at desc limit 10");

        List<CashSummaryLine> recent = jdbc.queryForList(recentSql.toString(), recentArgs.toArray())
                .stream()
                .map(PartyMoneyQuery::toCashSummaryLine)
                .toList();

        return new CashSummary(
                partyId,
                (String) agg.get("party_name"),
                (String) agg.get("party_type"),
                totalPaid,
                (BigDecimal) agg.get("withheld"),
                movementCount,
                day(agg.get("last_date")),
                recent,
                (BigDecimal) agg.get("received"),
                ((Number) agg.get("receipts")).intValue(),
                day(agg.get("last_receipt")),
                (Boolean) agg.get("receives"),
                (Boolean) agg.get("pays"),
                left(me, partyId, projectId)
        );
    }

    /** The figure of his account (ST1), one contract after the other, never calculated here. */
    private BigDecimal left(AppUser me, UUID partyId, UUID projectId) {
        return accounts.standings(me).stream().filter(s -> s.head().partyId().equals(partyId) && (projectId == null || s.head().projectId().equals(projectId)))
                .map(s -> s.account().left()).reduce(BigDecimal::add).orElse(null);
    }

    /** Mapper for CashSummaryLine. */
    private static CashSummaryLine toCashSummaryLine(Map<String, Object> row) {
        return new CashSummaryLine(
                (UUID) row.get("id"),
                day(row.get("movement_date")),
                (BigDecimal) row.get("amount"),
                (String) row.get("movement_type"),
                (String) row.get("status"),
                (String) row.get("payment_mode"),
                (String) row.get("voucher_no"),
                (String) row.get("label"),
                (UUID) row.get("project_id"),
                (String) row.get("project_name"),
                (UUID) row.get("pot_id"),
                (String) row.get("pot_name")
        );
    }

    private static LocalDate day(Object value) {
        return value == null ? null : value instanceof Date d ? d.toLocalDate() : LocalDate.parse(value.toString());
    }

    private AppUser currentUser(Authentication auth) {
        return users.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }
}
