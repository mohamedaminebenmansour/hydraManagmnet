package tn.hydra.place;

import com.jayway.jsonpath.JsonPath;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tn.hydra.support.TrenchCompany;
import tn.hydra.user.AppUserRepository;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T402 (docs/modules/line/cout-du-rocher.md CR1 to CR9): what the rock took beside the earth. 100 m of line, the rock between 540 and 560. What was not said is null, never 0. Invented data only. */
class RockCostTest extends TrenchCompany {

    private static final String COST = "/api/places/rocks/cost?projectId=";
    @Autowired private RockCost cost;
    @Autowired private AppUserRepository users;
    private UUID digger, breaker;

    private UUID machine(String name) { return id("insert into site_resource (org_id, kind, name, created_by) values (?, 'MACHINE', ?, ?) returning id", org, name, gerantId); }

    private UUID said(int from, int to, int ago, String ground, UUID article) {
        UUID e = id("insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, note, asked_article_id) values (gen_random_uuid(), ?, ?, 'WORK', 'mobile', ?, now() - ? * interval '1 day', 'Conduite A', ?) returning id", org, site, chiefId, ago, article);
        jdbc.update("insert into lin_seen (id, org_id, project_id, line_id, step, from_pk, to_pk, seen_on, created_by) values (?, ?, ?, ?, 'Tranchée', ?, ?, current_date - ?, ?)", e, org, site, line, from, to, ago, chiefId);
        if (ground != null) jdbc.update("insert into lin_ground (org_id, seen_id, kind, from_pk, to_pk) values (?, ?, ?, ?, ?)", org, e, ground, from, to);
        return e;
    }

    private UUID sheet(int ago) { return id("insert into site_day (id, org_id, project_id, day, created_by) values (gen_random_uuid(), ?, ?, current_date - ?, ?) returning id", org, site, ago, gerantId); }

    private void worked(UUID sheet, int position, UUID machine, String hours, String fuel, UUID article) {
        jdbc.update("insert into site_day_line (org_id, day_id, position, resource_id, quantity, hours, fuel_litres, article_id) values (?, ?, ?, ?, 1, ?::numeric, ?::numeric, ?)", org, sheet, position, machine, hours, fuel, article);
    }

    @BeforeEach
    void fiveDays() {
        digger = machine("Pelle");
        breaker = machine("Brise-roche");
        UUID first = said(500, 540, 5, "EARTH", dig);
        worked(sheet(5), 1, digger, "8", "80", dig);
        said(540, 550, 4, null, dig);                                       // the rock is measured by the office: the ground comes from there
        UUID rocky = sheet(4);
        worked(rocky, 1, digger, "8", "60", dig);
        worked(rocky, 2, breaker, "8", null, null);
        worked(sheet(3), 1, breaker, "7", "50", dig);                       // it breaks all the day, no metre
        said(550, 560, 2, null, dig);
        said(560, 570, 2, "EARTH", dig);                                    // and no sheet that day
        said(570, 580, 1, null, dig);
        worked(sheet(1), 1, machine("Camion"), "6", "30", lump);            // another work
        jdbc.update("insert into lin_seen (id, org_id, project_id, line_id, step, from_pk, to_pk, seen_on, implied_by, created_by) values (gen_random_uuid(), ?, ?, ?, 'Tranchée', 580, 600, current_date, ?, ?)", org, site, line, first, chiefId);
    }

    private String page() { return ok(get(boss, COST + site)); }

    private static Object side(String json, String kind, String field) { return JsonPath.<List<Object>>read(json, "$.sides[?(@.kind == '" + kind + "')]." + field).getFirst(); }

    @Test
    void rockBesideEarth_andWhatWasNotSaidIsNotZero() {
        String p = page();
        assertThat(JsonPath.<List<String>>read(p, "$.days[*].kind")).containsExactly("UNSAID", "MIXED", "NO_METRES", "ROCK", "EARTH");
        assertThat(List.of(side(p, "EARTH", "days"), side(p, "EARTH", "metres"), side(p, "EARTH", "perDay"), side(p, "EARTH", "hours"), side(p, "EARTH", "hoursPerMetre"), side(p, "EARTH", "fuel"), side(p, "EARTH", "litresPerMetre")))
                .containsExactly(1, 40.0, 40.0, 8.0, 0.2, 80.0, 2.0);
        assertThat(List.of(side(p, "ROCK", "days"), side(p, "ROCK", "metres"), side(p, "ROCK", "perDay"), side(p, "ROCK", "hours"), side(p, "ROCK", "hoursPerMetre"), side(p, "ROCK", "fuel"), side(p, "ROCK", "fuelDays"))).containsExactly(1, 10.0, 10.0, 16.0, 1.6, 60.0, 0);
        assertThat(side(p, "ROCK", "litresPerMetre")).as("one machine did not say its fuel: no fuel for one metre").isNull();
        assertThat(JsonPath.<List<Integer>>read(p, "$.days[?(@.kind == 'ROCK')].noFuel")).containsExactly(1);
        assertThat(side(p, "MIXED", "hours")).as("no sheet: not said, never 0").isNull();
        assertThat(side(p, "MIXED", "metres")).isEqualTo(20.0);
        assertThat(side(p, "UNSAID", "hours")).as("the truck did another work").isNull();
        assertThat(JsonPath.<List<Boolean>>read(p, "$.days[?(@.kind == 'UNSAID')].machines[*].counted")).containsExactly(false);
        assertThat(List.of(side(p, "NO_METRES", "days"), side(p, "NO_METRES", "hours"))).containsExactly(1, 7.0);
        assertThat(num(p, "$.noDay.unsaid")).as("deduced from the pipe: no day").isEqualByComparingTo("20");
        // every figure is the sum of its days, and nothing of the trench is lost or counted twice
        BigDecimal days = JsonPath.<List<Number>>read(p, "$.days[*]['rock','earth','unsaid']").isEmpty() ? null : JsonPath.<List<Number>>read(p, "$.sides[*].metres").stream().map(n -> new BigDecimal(n.toString())).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertThat(days.add(num(p, "$.noDay.unsaid"))).isEqualByComparingTo(num(ok(get(boss, "/api/places/lines/" + line + "/trench")), "$.metres"));
    }

    /** The same metres said again keep their first day; a refused entry takes its day away. */
    @Test
    void aMetreHasOneDay_andARefusalTakesItAway() {
        said(500, 550, 0, "EARTH", dig);
        assertThat(JsonPath.<List<String>>read(page(), "$.days[*].day")).doesNotContain(today.toString());
        jdbc.update("update site_entry set status = 'REFUSED', refuse_reason = 'Erreur', decided_by = ?, decided_at = now() where org_id = ? and (captured_at at time zone 'Africa/Tunis')::date <= current_date - 4 and kind = 'WORK'", gerantId, org);
        String p = page();
        assertThat(JsonPath.<List<String>>read(p, "$.days[*].day")).contains(today.toString()).contains(today.minusDays(4).toString());
        assertThat(JsonPath.<List<String>>read(p, "$.days[?(@.day == '" + today.minusDays(4) + "')].kind")).as("the machines worked, the metres are gone").containsExactly("NO_METRES");
    }

    @Test
    void oneMonth_theFile_andWhoReads() throws Exception {
        YearMonth far = YearMonth.from(today).minusMonths(6);
        String none = ok(get(boss, COST + site + "&month=" + far));
        assertThat(JsonPath.<List<Object>>read(none, "$.days")).isEmpty();
        assertThat(JsonPath.<List<String>>read(none, "$.months")).isNotEmpty();
        assertThat(side(none, "ROCK", "hours")).isNull();
        LocalDate rocky = today.minusDays(4);
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(cost.export(users.findById(gerantId).orElseThrow(), site, null)))) {
            var s = wb.getSheetAt(0);
            assertThat(s.getLastRowNum()).isEqualTo(5);
            assertThat(s.getRow(2).getCell(5).getStringCellValue()).isEqualTo("pas dit");
            assertThat(s.getRow(4).getCell(0).getLocalDateTimeCellValue().toLocalDate()).isEqualTo(rocky);
            assertThat(s.getRow(4).getCell(5).getNumericCellValue()).isEqualTo(16);
        }
        assertThat(get(boss, COST + site + "&month=demain").statusCode()).isEqualTo(400);
        assertThat(get(member("MECHANIC", site), COST + site).statusCode()).isEqualTo(403);
        assertThat(get(boss, COST + otherSite).statusCode()).as("not his chantier").isEqualTo(404);
        assertThat(get(stranger(), COST + site).statusCode()).as("another company").isEqualTo(404);
        assertThat(get(stranger(), "/api/places/rocks/cost/export?projectId=" + site).statusCode()).isEqualTo(404);
    }
}
