package tn.hydra.field.crew;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

/** T217 (docs/modules/field/pointage.md PT-14, PT-15): the month of each of our people on one chantier. It counts days and hours; it never says overtime nor an amount. */
@Service
public class CrewPersons {

    /** days: 1, 0.5, or 0 = absent. */
    /** came: there, and no work that day (rain, breakdown, waiting): not a day worked, not an absence (PT-4b). */
    public record Mark(LocalDate day, BigDecimal days, BigDecimal hours, boolean came) {}

    public record Person(UUID id, String name, String trade, List<Mark> marks, BigDecimal days, long halves, long absences, BigDecimal hours, long came) {}

    /** on: the company uses names. The sums are those of every person found, not of the page. */
    public record Page(boolean on, List<Person> items, long total, int page, int size, BigDecimal days, long absences, BigDecimal hours) {}

    private static final int SIZE = 50;
    private static final BigDecimal HALF = new BigDecimal("0.5");

    private final JdbcTemplate jdbc;
    private final CrewNames names;
    private final CrewMonth months;

    public CrewPersons(JdbcTemplate jdbc, CrewNames names, CrewMonth months) {
        this.jdbc = jdbc;
        this.names = names;
        this.months = months;
    }

    @Transactional(readOnly = true)
    public Page page(AppUser me, UUID projectId, LocalDate month, String q, int page) {
        List<Person> all = all(me, projectId, month, q);
        int p = Math.max(page, 0);
        return new Page(names.on(me.getOrgId()), all.stream().skip((long) p * SIZE).limit(SIZE).toList(), all.size(), p, SIZE, sum(all, Person::days), all.stream().mapToLong(Person::absences).sum(), sum(all, Person::hours));
    }

    private List<Person> all(AppUser me, UUID projectId, LocalDate month, String q) {
        UUID site = months.site(me, projectId, months.sites(me));
        if (site == null || !names.on(me.getOrgId())) return List.of();
        record Key(UUID id, String name, String trade) {}
        Map<Key, List<Mark>> found = new LinkedHashMap<>();
        jdbc.query("""
                select w.id, coalesce(n.name, ?), r.name, d.day, sum(case when x.hours = 0 then 0 when x.mark = 'PRESENT' then 1 when x.mark = 'HALF' then 0.5 else 0 end), sum(x.hours), bool_or(x.mark <> 'ABSENT') and sum(x.hours) = 0
                  from site_day_worker x join site_day d on d.id = x.day_id join site_worker w on w.id = x.worker_id join site_resource r on r.id = w.resource_id left join site_worker_name n on n.worker_id = w.id
                 where x.org_id = ? and d.project_id = ? and d.day >= ? and d.day < ? group by w.id, n.name, r.name, d.day order by lower(n.name) nulls last, w.id, d.day
                """, rs -> {
            found.computeIfAbsent(new Key(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3)), k -> new ArrayList<>()).add(new Mark(rs.getObject(4, LocalDate.class), rs.getBigDecimal(5), rs.getBigDecimal(6), rs.getBoolean(7)));
        }, CrewNames.GONE, me.getOrgId(), site, Date.valueOf(month), Date.valueOf(month.plusMonths(1)));
        String asked = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        return found.entrySet().stream().filter(e -> (e.getKey().name() + " " + e.getKey().trade()).toLowerCase(Locale.ROOT).contains(asked)).map(e -> person(e.getKey().id(), e.getKey().name(), e.getKey().trade(), e.getValue())).toList();
    }

    private static Person person(UUID id, String name, String trade, List<Mark> marks) {
        return new Person(id, name, trade, marks, sum(marks, Mark::days), marks.stream().filter(m -> m.days().compareTo(HALF) == 0).count(), marks.stream().filter(m -> m.days().signum() == 0 && !m.came()).count(), sum(marks, Mark::hours), marks.stream().filter(Mark::came).count());
    }

    private static <T> BigDecimal sum(List<T> all, Function<T, BigDecimal> of) { return all.stream().map(of).reduce(BigDecimal.ZERO, BigDecimal::add); }

    /** One column per day: 1, 0,5, 0 (came, no work) or A (absent), as in the notebook, and a place to sign. */
    public byte[] export(AppUser me, UUID projectId, LocalDate month, String q) {
        List<Person> all = all(me, projectId, month, q);
        int days = month.lengthOfMonth(), size = days + 7;
        String[] head = new String[size];
        head[0] = "Nom";
        head[1] = "Métier";
        for (int i = 1; i <= days; i++) head[i + 1] = String.valueOf(i);
        String[] ends = {"Journées", "Demi-journées", "Absences", "Heures", "Signature"};
        System.arraycopy(ends, 0, head, days + 2, ends.length);
        List<Object[]> rows = new ArrayList<>();
        for (Person p : all) {
            Object[] line = new Object[size];
            line[0] = p.name();
            line[1] = p.trade();
            p.marks().forEach(m -> line[m.day().getDayOfMonth() + 1] = m.days().signum() == 0 && !m.came() ? "A" : m.days());
            line[days + 2] = p.days();
            line[days + 3] = p.halves();
            line[days + 4] = p.absences();
            line[days + 5] = p.hours();
            rows.add(line);
        }
        Object[] total = new Object[size];
        total[0] = "Total";
        total[days + 2] = sum(all, Person::days);
        total[days + 5] = sum(all, Person::hours);
        rows.add(total);
        return ExcelTable.write("Pointage par personne", head, rows);
    }
}
