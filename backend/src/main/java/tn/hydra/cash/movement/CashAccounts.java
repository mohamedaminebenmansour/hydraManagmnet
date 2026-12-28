package tn.hydra.cash.movement;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.CashService.BalanceResponse;
import tn.hydra.cash.CashService.PotResponse;
import tn.hydra.cash.count.BalanceVisibility;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static tn.hydra.cash.movement.CashText.jsonEscape;
import static tn.hydra.cash.movement.CashText.toInstant;

/**
 * Cash boxes and bank accounts: list, open, balance (T14).
 * A balance is always computed from the validated movements, never stored (DB-06).
 */
@Service
public class CashAccounts {

    private final JdbcTemplate jdbc;
    private final EventLogService audit;
    private final BalanceVisibility visibility;
    private final CashAccess cashAccess;

    public CashAccounts(JdbcTemplate jdbc, EventLogService audit, BalanceVisibility visibility, CashAccess cashAccess) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.visibility = visibility;
        this.cashAccess = cashAccess;
    }

    /** List pots visible to caller: COMPANY pots + PROJECT pots for projects they can access. */
    public List<PotResponse> listPots(Authentication auth) {
        AppUser me = cashAccess.currentUser(auth);

        // Company accounts: BANK_READ or the holder. Who prepares a payment only gets the name, to choose it (T16).
        List<PotResponse> result = new ArrayList<>(jdbc.queryForList("""
                select id, org_id, type, project_id, name, currency, active, created_at, holder_id,
                       case when sees then bank_name end as bank_name, rib
                from (select c.*, hydra_sees_pot(c.id, ?) as sees from cash_pot c where c.org_id = ? and c.type in ('COMPANY', 'BANK', 'CURRENT')) c
                where sees or hydra_has_permission(?, 'CASH_DRAFT') order by active desc, type desc, name asc
                """, me.getId(), me.getOrgId(), me.getId())
                .stream().map(CashAccounts::toPotResponse).toList());

        // PROJECT pots — only for projects the caller is a member of (or owner)
        if (Boolean.TRUE.equals(me.getIsOwner())) {
            result.addAll(jdbc.queryForList("""
                    select id, org_id, type, project_id, name, currency, active, created_at, bank_name, rib, holder_id
                    from cash_pot
                    where org_id = ? and type = 'PROJECT'
                    order by active desc, name asc
                    """, me.getOrgId())
                    .stream().map(CashAccounts::toPotResponse).toList());
        } else {
            result.addAll(jdbc.queryForList("""
                    select cp.id, cp.org_id, cp.type, cp.project_id, cp.name, cp.currency, cp.active, cp.created_at,
                           cp.bank_name, cp.rib, cp.holder_id
                    from cash_pot cp
                    where cp.org_id = ? and cp.type = 'PROJECT'
                      and exists (
                        select 1 where hydra_sees_project(cp.project_id, ?, 'CASH_READ')
                      )
                    order by cp.active desc, cp.name asc
                    """, me.getOrgId(), me.getId())
                    .stream().map(CashAccounts::toPotResponse).toList());
        }

        return result;
    }

    /**
     * Ensure the org has its "Caisse centrale" (COMPANY pot). Idempotent —
     * if it already exists (and is active), returns it.
     */
    @Transactional
    public PotResponse ensureCompanyPot(Authentication auth) {
        AppUser me = cashAccess.currentUser(auth);
        cashAccess.requireCanWrite(auth, me, null, "ensure-company-pot");

        // Try to fetch existing active company pot
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select id, org_id, type, project_id, name, currency, active, created_at, bank_name, rib, holder_id
                from cash_pot
                where org_id = ? and type = 'COMPANY' and active = true
                limit 1
                """, me.getOrgId());
        if (!rows.isEmpty()) {
            return toPotResponse(rows.get(0));
        }

        // Also check for an INACTIVE one to reactivate
        List<Map<String, Object>> inactive = jdbc.queryForList(
                "select id from cash_pot where org_id = ? and type = 'COMPANY' and active = false limit 1",
                me.getOrgId());
        if (!inactive.isEmpty()) {
            UUID id = (UUID) inactive.get(0).get("id");
            jdbc.update("update cash_pot set active = true where id = ?", id);
            return getPot(auth, id);
        }

        // Create a fresh one
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into cash_pot (id, org_id, type, project_id, name, currency, active, created_at)
                values (?, ?, 'COMPANY', null, 'Caisse centrale', 'TND', true, now())
                """, id, me.getOrgId());

        audit.log("CASH_POT_CREATED", "cash_pot", id,
                "{\"type\":\"COMPANY\",\"name\":\"Caisse centrale\"}");

        return getPot(auth, id);
    }

    /**
     * Ensure a PROJECT pot exists for the given project. Idempotent.
     * Name defaults to "Caisse <project name>".
     */
    @Transactional
    public PotResponse ensureProjectPot(Authentication auth, UUID projectId) {
        AppUser me = cashAccess.currentUser(auth);
        cashAccess.requireProjectAccess(me, projectId);

        // Check existing
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select id, org_id, type, project_id, name, currency, active, created_at, bank_name, rib, holder_id
                from cash_pot
                where org_id = ? and project_id = ? and type = 'PROJECT'
                limit 1
                """, me.getOrgId(), projectId);
        if (!rows.isEmpty()) {
            // Reactivate if needed
            Map<String, Object> row = rows.get(0);
            if (!Boolean.TRUE.equals(row.get("active"))) {
                jdbc.update("update cash_pot set active = true where id = ?", row.get("id"));
            }
            return toPotResponse(row);
        }

        // Get project name for the pot name
        String projectName = jdbc.queryForObject(
                "select name from project where id = ? and org_id = ?",
                String.class, projectId, me.getOrgId());
        if (projectName == null) {
            throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Projet introuvable");
        }
        String potName = "Caisse " + projectName;

        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into cash_pot (id, org_id, type, project_id, name, currency, active, created_at)
                values (?, ?, 'PROJECT', ?, ?, 'TND', true, now())
                """, id, me.getOrgId(), projectId, potName);

        audit.log("CASH_POT_CREATED", "cash_pot", id,
                "{\"type\":\"PROJECT\",\"projectId\":\"" + projectId + "\",\"name\":\"" + jsonEscape(potName) + "\"}");

        return getPot(auth, id);
    }

    /** Get one pot — must belong to caller's org. PROJECT pots also require project access. */
    public PotResponse getPot(Authentication auth, UUID id) {
        AppUser me = cashAccess.currentUser(auth);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select id, org_id, type, project_id, name, currency, active, created_at, bank_name, rib, holder_id
                from cash_pot
                where id = ? and org_id = ?
                """, id, me.getOrgId());
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("POT_NOT_FOUND", "Caisse introuvable");
        }
        PotResponse pot = toPotResponse(rows.get(0));
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select hydra_sees_pot(?, ?)", Boolean.class, id, me.getId()))) {
            throw new ResourceNotFoundException("POT_NOT_FOUND", "Caisse introuvable");
        }
        return pot;
    }

    /** Balance for a pot — SUM of POSTED movements. */
    public BalanceResponse balance(Authentication auth, UUID potId) {
        AppUser me = cashAccess.currentUser(auth);
        PotResponse pot = getPot(auth, potId); // validates access

        Map<String, Object> b = jdbc.queryForMap("""
                select coalesce(sum(signed_amount), 0) as balance,
                       coalesce(sum(signed_amount) filter (where money_kind <> 'REAL'), 0) as non_real,
                       coalesce(sum(signed_amount) filter (where money_kind = 'REAL'), 0) as real_amount
                  from cash_pot_leg where pot_id = ?
                """, pot.id());
        Map<String, Object> t = jdbc.queryForMap("""
                select coalesce(sum(amount) filter (where from_pot_id = ?), 0) as transit_out,
                       coalesce(sum(amount) filter (where to_pot_id = ?), 0) as transit_in
                  from cash_movement where status = 'IN_TRANSIT' and (from_pot_id = ? or to_pot_id = ?)
                """, pot.id(), pot.id(), pot.id(), pot.id());
        // `47` B: sent but not received (« Reçu en partie »): in no box, shown on both until the gérant decides (D144).
        BigDecimal gap = jdbc.queryForObject("""
                select coalesce(sum(-g.amount), 0) from cash_gap g join cash_movement m on m.id = g.movement_id
                 where g.status = 'OPEN' and (m.from_pot_id = ? or m.to_pot_id = ?)
                """, BigDecimal.class, pot.id(), pot.id());
        return new BalanceResponse(pot.id(), (BigDecimal) b.get("balance"), pot.currency(),
                (BigDecimal) b.get("non_real"), (BigDecimal) b.get("real_amount"),
                (BigDecimal) t.get("transit_out"), (BigDecimal) t.get("transit_in"), gap, false);
    }

    /**
     * Pure balance computation: SUM(POSTED IN to pot) - SUM(POSTED OUT from pot)
     * + SUM(POSTED TRANSFER to pot) - SUM(POSTED TRANSFER from pot).
     * Visible to the service only — used by post() to enforce the no-overdraft rule.
     */
    private BigDecimal computeBalance(UUID potId) {
        // V1.1: legs of view cash_pot_leg (V66) — money in transit has left the sender, not reached the box yet.
        BigDecimal bal = jdbc.queryForObject(
                "select coalesce(sum(signed_amount), 0) from cash_pot_leg where pot_id = ?", BigDecimal.class, potId);
        return bal == null ? BigDecimal.ZERO : bal;
    }

    /**
     * No-overdraft guard: refuses (CAISSE_INSUFFISANTE) when balance - amount < 0; a current account (D180) is a debt, never short.
     * lock=true takes the pot row lock (FOR UPDATE) first, so two concurrent posts
     * on the same pot are serialized and the second one sees the first one's OUT.
     * lock=false is the early warning at submit time; the locked check at posting
     * time is the one that counts. Returns the balance after the movement.
     */
    public BigDecimal requireSufficientBalance(UUID potId, UUID orgId, BigDecimal amount, boolean lock) {
        List<String> names = jdbc.queryForList(
                "select case when type <> 'CURRENT' then name end from cash_pot where id = ? and org_id = ?" + (lock ? " for update" : ""),
                String.class, potId, orgId);
        if (names.isEmpty()) {
            throw new ResourceNotFoundException("POT_NOT_FOUND", "Caisse introuvable");
        }
        BigDecimal before = computeBalance(potId);
        BigDecimal after = before.subtract(amount);
        if (after.signum() < 0 && names.get(0) != null) {
            throw new BusinessRuleException("CAISSE_INSUFFISANTE",
                    "Solde insuffisant dans la caisse « " + names.get(0) + " » : "
                            + (visibility.hiddenFromCaller(potId) ? "comptez d'abord la caisse, " : formatTnd(before) + " TND disponibles, ")
                            + formatTnd(amount) + " TND demandés. Une entrée d'argent manque ? Écrivez-la d'abord.");
        }
        return after;
    }

    /** French amount: "63 000,000". New DecimalFormat per call (not thread-safe). */
    private static String formatTnd(BigDecimal amount) {
        DecimalFormatSymbols symbols = new DecimalFormatSymbols(Locale.FRANCE);
        symbols.setGroupingSeparator(' ');
        symbols.setDecimalSeparator(',');
        return new DecimalFormat("#,##0.000", symbols).format(amount);
    }

    private static PotResponse toPotResponse(Map<String, Object> row) {
        return new PotResponse(
                (UUID) row.get("id"),
                (UUID) row.get("org_id"),
                (String) row.get("type"),
                (UUID) row.get("project_id"),
                (String) row.get("name"),
                (String) row.get("currency"),
                Boolean.TRUE.equals(row.get("active")),
                toInstant(row.get("created_at")),
                (String) row.get("bank_name"),
                tn.hydra.common.RibKey.masked((String) row.get("rib")),
                (UUID) row.get("holder_id")
        );
    }
}
