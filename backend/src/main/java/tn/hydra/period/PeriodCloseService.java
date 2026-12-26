package tn.hydra.period;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.check.CheckMonth;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate;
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

    /** closedWith (D220): the month was never closed itself, but a later close covers it; the label of the first later one. */
    public record MonthState(String month, String label, boolean closed, String scope, Instant closedAt,
                             String closedBy, Instant reopenedAt, String reopenedBy, String reopenReason, String closedWith) {}

    /** forceReason (V1.2, D140): the gérant closes a company month that still has bank lines « à expliquer ». */
    public record CloseRequest(String month, UUID projectId, String forceReason) {
        @com.fasterxml.jackson.annotation.JsonCreator
        public CloseRequest {}

        public CloseRequest(String month, UUID projectId) {
            this(month, projectId, null);
        }
    }

    public record ReopenRequest(String month, UUID projectId, String reason) {}

    private static final tools.jackson.databind.ObjectMapper JSON = new tools.jackson.databind.ObjectMapper();

    private final JdbcTemplate jdbc;
    private final ControlGate gate;
    private final AppUserRepository users;
    private final EventLogService audit;
    private final MonthChecks checks;
    private final CheckMonth proofs;

    public PeriodCloseService(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit,
                              MonthChecks checks, CheckMonth proofs, ControlGate gate) {
        this.gate = gate;
        this.proofs = proofs;
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
        this.checks = checks;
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
        List<LocalDate> closes = closesFrom(me.getOrgId(), LocalDate.of(year, 1, 1), projectId);
        List<MonthState> out = new ArrayList<>();
        for (int i = 1; i <= 12; i++) {
            LocalDate m = LocalDate.of(year, i, 1);
            Map<String, Object> a = active.get(m);
            Map<String, Object> ro = lastReopened.get(m);
            out.add(new MonthState(YearMonth.of(year, i).toString(), monthLabel(m), a != null,
                    a == null ? null : (a.get("project_id") == null ? "COMPANY" : "PROJECT"),
                    a == null ? null : instant(a.get("closed_at")), a == null ? null : (String) a.get("closed_by"),
                    ro == null ? null : instant(ro.get("reopened_at")), ro == null ? null : (String) ro.get("reopened_by"),
                    ro == null ? null : (String) ro.get("reopen_reason"),
                    a != null ? null : closes.stream().filter(c -> c.isAfter(m)).findFirst().map(PeriodCloseService::monthLabel).orElse(null)));
        }
        return out;
    }

    /** The months closed for this scope since a day, the oldest first. A company close covers every chantier. */
    private List<LocalDate> closesFrom(UUID orgId, LocalDate from, UUID projectId) {
        return jdbc.query("""
                select distinct month from period_close where org_id = ? and month >= ? and reopened_at is null
                   and (project_id is null or project_id = ?::uuid) order by month
                """, (rs, i) -> rs.getDate(1).toLocalDate(), orgId, from, projectId);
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
        closesFrom(me.getOrgId(), month.plusMonths(1), projectId).stream().findFirst().ifPresent(later -> {
            throw new BusinessRuleException("ALREADY_CLOSED", "Le mois de " + monthLabel(month) + " est déjà fermé par la clôture de " + monthLabel(later) + ".");
        });
        // V1.6 (D146): the same list as the page « Valider le mois ». Only the gérant goes on, with a reason.
        String force = req.forceReason() == null ? "" : req.forceReason().trim();
        List<MonthChecks.Check> blocks = checks.blocking(me, month, projectId);
        if (!blocks.isEmpty() && (force.isEmpty() || !Boolean.TRUE.equals(me.getIsOwner()))) {
            throw new BusinessRuleException(blocks.get(0).code(), blocks.get(0).message());
        }
        List<MonthChecks.Check> left = checks.warnings(me, month, projectId);                 // read before the close: it is the list the person saw
        List<MonthChecks.Soft> soft = checks.soft(me, month, projectId);
        UUID id = jdbc.queryForObject("""
                insert into period_close (org_id, project_id, month, closed_by) values (?, ?, ?, ?) returning id
                """, UUID.class, me.getOrgId(), projectId, month, me.getId());
        if (projectId == null) proofs.take(me, id, month);               // T38 S3: the picture of the controls, once
        // T42 (MB8, MB9): the controls of the company ask their reason here, and the whole list of the day is kept with it.
        gate.pass(me, "period_close", id, projectId, soft.stream().filter(s -> s.mode() != Control.Mode.BLOCK).map(MonthChecks.Soft::found).toList(), force);
        Map<String, Object> kept = new java.util.LinkedHashMap<>();
        kept.put("month", month.toString());
        kept.put("projectId", projectId == null ? null : projectId.toString());
        if (!blocks.isEmpty()) kept.put("forcedWith", blocks.stream().map(MonthChecks.Check::code).toList());
        if (!force.isEmpty()) kept.put("reason", force.replaceAll("\\s", " "));
        List<String> missing = java.util.stream.Stream.concat(blocks.stream(), left.stream()).map(MonthChecks.Check::message).toList();
        if (!missing.isEmpty()) kept.put("missing", missing);
        audit.log("PERIOD_CLOSED", "period_close", id, JSON.writeValueAsString(kept));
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
        // D220: a later close would keep this month frozen, and its closing balances depend on this one.
        List<LocalDate> later = closesFrom(me.getOrgId(), month.plusMonths(1), projectId);
        if (!later.isEmpty()) {
            throw new BusinessRuleException("LATER_MONTH_CLOSED", "Le mois de " + monthLabel(later.getLast()) + " est clôturé et ses soldes dépendent de "
                    + monthLabel(month) + ". Rouvrez d'abord le mois le plus récent.");
        }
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

    MonthState state(Authentication auth, LocalDate month, UUID projectId) {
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
