package tn.hydra.cash.forecast;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Array;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * T31, PV5: the tax dates of a company. Until it saves its own, the defaults below, to confirm with its accountant (`52` K-09).
 * A day after the end of a month is its last day. An amount left empty counts 0 and is said (« montant à saisir »).
 */
@Component
public class TaxCalendar {

    /** One échéance. months: 1 to 12. amount null: not known yet. */
    public record Tax(String label, List<Integer> months, int day, BigDecimal amount, boolean active) {}

    /** defaults: the company saved nothing, these are the dates of HYDRA. */
    public record Calendar(List<Tax> items, boolean defaults) {}

    /** One date of the calendar inside a period. */
    public record Due(String label, LocalDate date, BigDecimal amount) {}

    static final List<Tax> DEFAULTS = List.of(
            new Tax("Déclaration mensuelle (TVA, retenues à la source)", List.of(1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12), 28, null, true),
            new Tax("CNSS (déclaration et cotisations du trimestre)", List.of(1, 4, 7, 10), 15, null, true),
            new Tax("Acompte provisionnel (IS)", List.of(6, 9, 12), 28, null, true),
            new Tax("Déclaration annuelle de l'impôt sur les sociétés", List.of(3), 25, null, true));

    private static final int MAX = 30;
    private static final BigDecimal MAX_AMOUNT = new BigDecimal("1000000000");

    private final JdbcTemplate jdbc;
    private final EventLogService audit;

    public TaxCalendar(JdbcTemplate jdbc, EventLogService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Calendar read(UUID orgId) {
        List<Tax> saved = jdbc.query("""
                select label, months, day, amount, active from tax_calendar_item where org_id = ? order by position, label
                """, (rs, i) -> new Tax(rs.getString(1), months(rs.getArray(2)), rs.getInt(3), rs.getBigDecimal(4), rs.getBoolean(5)), orgId);
        return saved.isEmpty() ? new Calendar(DEFAULTS, true) : new Calendar(saved, false);
    }

    /** The dates of the active échéances from {@code from} to {@code to}, both included, in order. */
    public List<Due> dates(UUID orgId, LocalDate from, LocalDate to) {
        return dates(read(orgId).items(), from, to);
    }

    public static List<Due> dates(List<Tax> items, LocalDate from, LocalDate to) {
        List<Due> out = new ArrayList<>();
        for (YearMonth m = YearMonth.from(from); !m.isAfter(YearMonth.from(to)); m = m.plusMonths(1)) {
            for (Tax t : items) {
                if (!t.active() || !t.months().contains(m.getMonthValue())) continue;
                LocalDate d = m.atDay(Math.min(t.day(), m.lengthOfMonth()));
                if (!d.isBefore(from) && !d.isAfter(to)) out.add(new Due(t.label(), d, t.amount()));
            }
        }
        out.sort((a, b) -> a.date().compareTo(b.date()));
        return out;
    }

    /** Replaces the calendar. An empty list gives the defaults back. */
    @Transactional
    public Calendar change(AppUser me, List<Tax> asked) {
        if (asked == null) throw new BadRequestException("TAX_CALENDAR_INVALID", "Calendrier incomplet.");
        if (asked.size() > MAX) throw new BadRequestException("TAX_CALENDAR_TOO_LONG", "Au plus " + MAX + " échéances.");
        Set<String> labels = new HashSet<>();
        List<Tax> clean = new ArrayList<>();
        for (Tax t : asked) clean.add(check(t, labels));
        jdbc.update("delete from tax_calendar_item where org_id = ?", me.getOrgId());
        for (int i = 0; i < clean.size(); i++) {
            Tax t = clean.get(i);
            int position = i;
            Integer[] months = t.months().toArray(Integer[]::new);
            jdbc.update(c -> {
                var ps = c.prepareStatement("""
                        insert into tax_calendar_item (org_id, label, months, day, amount, active, position, created_by) values (?, ?, ?::smallint[], ?, ?, ?, ?, ?)
                        """);
                ps.setObject(1, me.getOrgId());
                ps.setString(2, t.label());
                ps.setArray(3, c.createArrayOf("integer", months));
                ps.setInt(4, t.day());
                ps.setBigDecimal(5, t.amount());
                ps.setBoolean(6, t.active());
                ps.setInt(7, position);
                ps.setObject(8, me.getId());
                return ps;
            });
        }
        audit.log("TAX_CALENDAR_CHANGED", "organization", me.getOrgId(), "{\"items\":" + clean.size() + "}");
        return read(me.getOrgId());
    }

    private static Tax check(Tax t, Set<String> labels) {
        String label = t == null || t.label() == null ? "" : t.label().trim().replaceAll("\\s+", " ");
        if (label.length() < 2 || label.length() > 80) throw new BadRequestException("TAX_LABEL_INVALID", "Chaque échéance a un nom de 2 à 80 caractères.");
        if (!labels.add(label.toLowerCase(Locale.ROOT))) throw new BadRequestException("TAX_LABEL_TWICE", "Deux échéances portent le nom « " + label + " ».");
        if (t.months() == null || t.months().isEmpty() || t.months().stream().anyMatch(m -> m == null || m < 1 || m > 12)) {
            throw new BadRequestException("TAX_MONTHS_INVALID", "« " + label + " » : choisissez au moins un mois.");
        }
        if (t.day() < 1 || t.day() > 31) throw new BadRequestException("TAX_DAY_INVALID", "« " + label + " » : le jour doit être entre 1 et 31.");
        if (t.amount() != null && (t.amount().signum() < 0 || t.amount().compareTo(MAX_AMOUNT) >= 0 || t.amount().stripTrailingZeros().scale() > 3)) {
            throw new BadRequestException("TAX_AMOUNT_INVALID", "« " + label + " » : le montant doit être positif, avec trois décimales au plus.");
        }
        return new Tax(label, List.copyOf(new TreeSet<>(t.months())), t.day(), t.amount(), t.active());
    }

    private static List<Integer> months(Array a) throws java.sql.SQLException {
        Object[] values = (Object[]) a.getArray();
        return Arrays.stream(values).map(v -> ((Number) v).intValue()).toList();
    }
}
