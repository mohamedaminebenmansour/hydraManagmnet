package tn.hydra.period;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.count.CashCountRules;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * F8 (doc 36 P12, BR-X-16, D136): month closing, for the whole company or for one chantier.
 * Direction closes (PERIOD_CLOSE); only the gérant re-opens (PERIOD_REOPEN), with a reason; both are recorded and a
 * re-opened close stays in the table as history. The check itself is {@code hydra_month_closed} (service + trigger):
 * in F8 it guards purchase orders; caisse joins it in V1.
 */
@Service
public class PeriodCloseService {

    private static final String[] MONTHS = {"janvier", "février", "mars", "avril", "mai", "juin", "juillet", "août",
            "septembre", "octobre", "novembre", "décembre"};

    public record MonthState(String month, String label, boolean closed, String scope, Instant closedAt,
                             String closedBy, Instant reopenedAt, String reopenedBy, String reopenReason) {}

    /** forceReason (V1.2, D140): the gérant closes a company month that still has bank lines « à expliquer ». */
    public record CloseRequest(String month, UUID projectId, String forceReason) {
        @com.fasterxml.jackson.annotation.JsonCreator
        public CloseRequest {}

        public CloseRequest(String month, UUID projectId) {
            this(month, projectId, null);
        }
    }

    public record ReopenRequest(String month, UUID projectId, String reason) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final EventLogService audit;
    private final CashCountRules counts;

    public PeriodCloseService(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit,
                              CashCountRules counts) {
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
        this.counts = counts;
    }

    /** « mars 2026 ». */
    public static String monthLabel(LocalDate day) {
        return MONTHS[day.getMonthValue() - 1] + " " + day.getYear();
    }

    /**
     * The 12 months of a year for the company ({@code projectId} null) or for a chantier. For a chantier a month is
     * closed when the company or the chantier closed it ({@code scope} says which).
     */
    public List<MonthState> year(Authentication auth, int year, UUID projectId) {
        AppUser me = me(auth);
        if (year < 2000 || year > 2999) throw new BadRequestException("YEAR_INVALID", "Année invalide : " + year);
        if (projectId != null) requireProjectVisible(me, projectId);
        Map<LocalDate, Map<String, Object>> active = new HashMap<>();
        Map<LocalDate, Map<String, Object>> lastReopened = new HashMap<>();
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select c.month, c.project_id, c.closed_at, cu.full_name as closed_by, c.reopened_at,
                       ru.full_name as reopened_by, c.reopen_reason
                  from period_close c
                  join app_user cu on cu.id = c.closed_by
                  left join app_user ru on ru.id = c.reopened_by
                 where c.org_id = ? and extract(year from c.month) = ?
                   and (c.project_id is null or c.project_id is not distinct from ?)
                 order by c.closed_at
                """, me.getOrgId(), year, projectId);
        for (Map<String, Object> r : rows) {
            LocalDate m = ((java.sql.Date) r.get("month")).toLocalDate();
            if (r.get("reopened_at") == null) {
                // A company close wins over a chantier close for the label.
                if (!active.containsKey(m) || r.get("project_id") == null) active.put(m, r);
            } else {
                lastReopened.put(m, r);
            }
        }
        List<MonthState> out = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            LocalDate m = LocalDate.of(year, i, 1);
            Map<String, Object> a = active.get(m);
            Map<String, Object> ro = lastReopened.get(m);
            out.add(new MonthState(YearMonth.of(year, i).toString(), monthLabel(m), a != null,
                    a == null ? null : (a.get("project_id") == null ? "COMPANY" : "PROJECT"),
                    a == null ? null : instant(a.get("closed_at")), a == null ? null : (String) a.get("closed_by"),
                    ro == null ? null : instant(ro.get("reopened_at")), ro == null ? null : (String) ro.get("reopened_by"),
                    ro == null ? null : (String) ro.get("reopen_reason")));
        }
        return out;
    }

    @Transactional
    public MonthState close(Authentication auth, CloseRequest req) {
        AppUser me = me(auth);
        LocalDate month = month(req == null ? null : req.month());
        UUID projectId = req.projectId();
        if (projectId != null) requireProjectVisible(me, projectId);
        if (month.isAfter(LocalDate.now().withDayOfMonth(1))) {
            throw new BadRequestException("MONTH_IN_FUTURE", "On ne clôture pas un mois qui n'a pas commencé.");
        }
        Integer already = jdbc.queryForObject("""
                select count(*) from period_close
                 where org_id = ? and month = ? and reopened_at is null and project_id is not distinct from ?
                """, Integer.class, me.getOrgId(), month, projectId);
        if (already != null && already > 0) {
            throw new BusinessRuleException("ALREADY_CLOSED", "Le mois de " + monthLabel(month) + " est déjà clôturé.");
        }
        // V1.2 (D140, `15` I6): the bank is the truth; a company month with unexplained bank lines stays open.
        String force = req.forceReason() == null ? "" : req.forceReason().trim();
        boolean forced = false;
        // D142 (`47` M5): money still in transit would change the closed month when it is received.
        Integer transit = jdbc.queryForObject("""
                select count(*) from cash_movement m
                 where m.org_id = ? and m.status = 'IN_TRANSIT' and m.movement_date >= ? and m.movement_date < ?
                   and (?::uuid is null or hydra_cash_project(m.project_id, m.from_pot_id, m.to_pot_id) = ?::uuid)
                """, Integer.class, me.getOrgId(), month, month.plusMonths(1), projectId, projectId);
        boolean transitOpen = transit != null && transit > 0;
        if (transitOpen && (force.isEmpty() || !Boolean.TRUE.equals(me.getIsOwner()))) {
            throw new BusinessRuleException("TRANSIT_OPEN", transit + " envoi(s) d'argent de " + monthLabel(month)
                    + " ne sont pas encore reçus. Confirmez la réception ou annulez l'envoi avant de clôturer.");
        }
        // V1.4 (D144): boxes to count and gaps to decide.
        BusinessRuleException box = counts.beforeClosing(me.getOrgId(), month, projectId);
        if (box != null && (force.isEmpty() || !Boolean.TRUE.equals(me.getIsOwner()))) throw box;
        if (projectId == null) {
            Object[] open = jdbc.queryForObject("""
                    select count(*), coalesce(sum(l.amount), 0) from bank_line l
                      left join cash_movement m on m.id = l.movement_id
                     where l.org_id = ? and l.op_date >= ? and l.op_date < ?
                       and (l.status = 'UNMATCHED' or m.status = 'VOID')
                    """, (rs, i) -> new Object[] {rs.getLong(1), rs.getBigDecimal(2)},
                    me.getOrgId(), month, month.plusMonths(1));
            long n = open == null ? 0 : (Long) open[0];
            if (n > 0) {
                if (force.isEmpty() || !Boolean.TRUE.equals(me.getIsOwner())) {
                    throw new BusinessRuleException("BANK_UNEXPLAINED", n + " ligne(s) bancaire(s) de "
                            + monthLabel(month) + " restent à expliquer (total "
                            + String.format(java.util.Locale.FRANCE, "%,.3f", (java.math.BigDecimal) open[1])
                            + " TND). Rapprochez-les avant de clôturer.");
                }
                forced = true;
            }
        }
        UUID id = jdbc.queryForObject("""
                insert into period_close (org_id, project_id, month, closed_by) values (?, ?, ?, ?) returning id
                """, UUID.class, me.getOrgId(), projectId, month, me.getId());
        audit.log("PERIOD_CLOSED", "period_close", id,
                "{\"month\":\"" + month + "\",\"projectId\":" + (projectId == null ? "null" : "\"" + projectId + "\"")
                        + (forced ? ",\"forcedWithBankUnexplained\":true" : "")
                        + (transitOpen ? ",\"forcedWithTransit\":" + transit : "")
                        + (box != null ? ",\"forcedWith\":\"" + box.getCode() + "\"" : "")
                        + (forced || transitOpen || box != null ? ",\"reason\":\""
                                + force.replace("\\", "\\\\").replace("\"", "\\\"") + "\"" : "") + "}");
        return state(auth, month, projectId);
    }

    @Transactional
    public MonthState reopen(Authentication auth, ReopenRequest req) {
        AppUser me = me(auth);
        LocalDate month = month(req == null ? null : req.month());
        String reason = req.reason() == null ? "" : req.reason().trim();
        if (reason.isEmpty()) {
            throw new BadRequestException("REASON_REQUIRED", "Indiquez pourquoi ce mois est rouvert.");
        }
        UUID projectId = req.projectId();
        if (projectId != null) requireProjectVisible(me, projectId);
        List<UUID> ids = jdbc.queryForList("""
                update period_close set reopened_by = ?, reopened_at = now(), reopen_reason = ?
                 where org_id = ? and month = ? and reopened_at is null and project_id is not distinct from ?
                returning id
                """, UUID.class, me.getId(), reason, me.getOrgId(), month, projectId);
        if (ids.isEmpty()) {
            throw new ResourceNotFoundException("NOT_CLOSED", "Le mois de " + monthLabel(month) + " n'est pas clôturé.");
        }
        audit.log("PERIOD_REOPENED", "period_close", ids.get(0),
                "{\"month\":\"" + month + "\",\"projectId\":" + (projectId == null ? "null" : "\"" + projectId + "\"")
                        + ",\"reason\":\"" + reason.replace("\\", "\\\\").replace("\"", "\\\"") + "\"}");
        return state(auth, month, projectId);
    }

    private MonthState state(Authentication auth, LocalDate month, UUID projectId) {
        return year(auth, month.getYear(), projectId).get(month.getMonthValue() - 1);
    }

    /** « 2026-03 » → first day of the month. */
    static LocalDate month(String raw) {
        if (raw == null || raw.isBlank()) throw new BadRequestException("MONTH_REQUIRED", "Indiquez le mois (AAAA-MM).");
        try {
            return YearMonth.parse(raw.trim()).atDay(1);
        } catch (DateTimeParseException e) {
            throw new BadRequestException("MONTH_INVALID", "Mois invalide : " + raw + " (attendu AAAA-MM).");
        }
    }

    /** F5 rule: a chantier the user may not see answers 404. */
    private void requireProjectVisible(AppUser me, UUID projectId) {
        if (Boolean.TRUE.equals(me.getIsOwner())) {
            Integer n = jdbc.queryForObject("select count(*) from project where id = ? and org_id = ?",
                    Integer.class, projectId, me.getOrgId());
            if (n != null && n > 0) return;
        } else {
            Boolean ok = jdbc.queryForObject("select hydra_sees_project(?, ?, 'PERIOD_CLOSE')", Boolean.class,
                    projectId, me.getId());
            if (Boolean.TRUE.equals(ok)) return;
        }
        throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable");
    }

    private static Instant instant(Object o) {
        return o instanceof Timestamp t ? t.toInstant() : (o instanceof java.time.OffsetDateTime d ? d.toInstant() : null);
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }
}
