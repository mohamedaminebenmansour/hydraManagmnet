package tn.hydra.place;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.place.LineMath.Point;
import tn.hydra.place.LineMath.Span;
import tn.hydra.support.WebCompany;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T378 (docs/modules/line/quantites.md): the worked example gives its four figures; without levels, metres only. Invented data only. */
class TrenchTest extends WebCompany {

    /** docs/modules/line/metre-tranchee.md §2. */
    private static final String EXAMPLE = "Point;PK;Profondeur;Diamètre\\nP1;500;1,30;160\\nP2;560;1,55;160\\nP3;600;1,675;160";
    private final UUID line = UUID.randomUUID();
    private String boss;

    @BeforeEach
    void chief() { boss = member("CHEF_PROJET", site); }

    private void plan(String text) { ok(put(boss, "/api/places/lines", "{\"id\":\"" + line + "\",\"projectId\":\"" + site + "\",\"name\":\"Conduite A\",\"text\":\"" + text + "\",\"version\":null}")); }

    private void rock(int from, int to) { ok(post(boss, "/api/places/rocks/measures", "{\"id\":\"" + UUID.randomUUID() + "\",\"lineId\":\"" + line + "\",\"from\":" + from + ",\"to\":" + to + "}")); }

    private String trench(String who, String more) { return ok(get(who, "/api/places/lines/" + line + "/trench?" + more)); }

    private static String two(String json, String key) { Object v = JsonPath.<List<Object>>read(json, "$.rows[?(@.key == '" + key + "')].volume").getFirst(); return v == null ? null : new BigDecimal(v.toString()).setScale(2, RoundingMode.HALF_UP).toPlainString(); }

    private static BigDecimal metres(String json, String key) { return new BigDecimal(JsonPath.<List<Object>>read(json, "$.rows[?(@.key == '" + key + "')].metres").getFirst().toString()); }

    private static String sizes(String width, String more) {
        return "{\"widthMin\":" + width + ",\"sideSpace\":0.20,\"bed\":0.10,\"bedWhere\":\"ALL\",\"cover\":0.10,\"sandWhere\":\"ROCK\",\"slope\":0,\"swelling\":1.30,\"digUnit\":null,\"rockUnit\":\"M3\",\"sandUnit\":null,\"fillUnit\":null" + more + "}";
    }

    private String change(String scope, String sizes) { return "{\"projectId\":\"" + site + "\"" + scope + ",\"sizes\":" + sizes + "}"; }

    @Test
    void theWorkedExample_givesItsFourFigures() {
        plan(EXAMPLE);
        rock(540, 560);
        String t = trench(boss, "what=PLAN");
        assertThat(new BigDecimal(two(t, "DIG")).add(new BigDecimal(two(t, "ROCK")))).as("excavation").isEqualByComparingTo("96.00");
        assertThat(two(t, "DIG")).isEqualTo("76.70");
        assertThat(two(t, "ROCK")).isEqualTo("19.30");
        assertThat(two(t, "SAND")).isEqualTo("3.92");
        assertThat(two(t, "FILL")).isEqualTo("90.07");
        assertThat(two(t, "PIPE")).isEqualTo("2.01");
        assertThat(two(t, "LEFT")).isEqualTo("5.93");
        assertThat(metres(t, "PIPE")).isEqualByComparingTo("100");
        assertThat(metres(t, "ROCK")).isEqualByComparingTo("20");
        assertThat(two(t, "ROCK_ACCEPTED")).as("measured is not accepted by the client").isEqualTo("0.00");
        assertThat(JsonPath.<List<String>>read(t, "$.rows[?(@.key == 'ROCK')].formula")).containsExactly("0,60 × (1,567 + 1,65) / 2 × 20,00 = 19,30 m³");
        assertThat(JsonPath.<List<String>>read(t, "$.rows[?(@.key == 'FILL')].formula")).containsExactly("96,00 − 2,01 − 3,92 = 90,07 m³");
        assertThat(JsonPath.<List<Object>>read(t, "$.cuttings")).as("cut at each point and where the rock starts and ends").hasSize(3);
        assertThat(JsonPath.<List<Object>>read(t, "$.missing")).isEmpty();
        assertThat(t).doesNotContain("amount", "price");
        String part = trench(boss, "what=PART&from=540&to=550");
        assertThat(metres(part, "ROCK")).isEqualByComparingTo("10");
        assertThat(get(boss, "/api/places/lines/" + line + "/trench?what=PART&from=550&to=540").statusCode()).isEqualTo(400);
        assertThat(get(boss, "/api/places/lines/" + line + "/trench?what=PART&from=100&to=540").statusCode()).isEqualTo(400);
    }

    /** Never an invented depth: a hole in the plan takes away the volumes, never the metres. */
    @Test
    void withoutLevels_metresOnly() {
        plan("Point;PK;Profondeur;Diamètre\\nP1;0;;160\\nP2;100;1,50;160\\nP3;200;1,50;160\\nP4;300;1,50;");
        String t = trench(boss, "what=PLAN");
        assertThat(metres(t, "DIG")).isEqualByComparingTo("300");
        for (String key : List.of("DIG", "FILL", "LEFT")) assertThat(two(t, key)).as(key).isNull();
        assertThat(JsonPath.<List<String>>read(t, "$.missing")).containsExactly("la profondeur entre P1 et P2");
        rock(100, 200);
        t = trench(boss, "what=PLAN");
        assertThat(two(t, "ROCK")).as("the rock is where the plan is complete").isEqualTo("96.00");
        assertThat(two(t, "DIG")).isNull();
        assertThat(two(trench(boss, "what=PART&from=100&to=300"), "DIG")).as("a complete part has its volume").isEqualTo("96.00");
    }

    @Test
    void openSides_theWidthOfABigPipe_andAShallowTrench() {
        TrenchSettings.Sizes open = new TrenchSettings.Sizes(new BigDecimal("0.60"), new BigDecimal("0.20"), new BigDecimal("0.10"), "ROCK", new BigDecimal("0.10"), "ALL", new BigDecimal("0.50"), new BigDecimal("1.30"), null, null, null, null);
        List<Point> plan = List.of(new Point("A", 0, null, null, null, null, 2.0, 500.0), new Point("B", 10, null, null, 12.0, 10.0, null, 500.0));
        TrenchMath.Result r = TrenchMath.of(plan, List.of(new Span(0, 10)), List.of(), List.of(), List.of(), open);
        assertThat(r.earth().volume()).as("width 0,50 + 2 × 0,20; no bed in earth; 0,90 × 2 + 0,5 × 2²").isEqualByComparingTo("38");
        assertThat(r.pieces().getFirst().formula()).isEqualTo("((0,90 × 2,00 + 0,50 × 2,00²) + (0,90 × 2,00 + 0,50 × 2,00²)) / 2 × 10,00 = 38,00 m³");
        assertThat(TrenchMath.of(plan, List.of(new Span(0, 6), new Span(4, 10)), List.of(), List.of(), List.of(), open).earth().metres()).as("the same metres twice count once").isEqualByComparingTo("10");
    }

    @Test
    void aContract_keepsItsCopy_whenTheCompanyChanges() {
        plan(EXAMPLE);
        ok(put(gerant, "/api/places/trench-settings", change("", sizes("0.70", ""))));
        UUID st = party("SUB", "ST-A");
        UUID contract = id("insert into sub_contract (org_id, reference, title, project_id, party_id, created_by) values (?, 'CT-1', 'Pose', ?, ?, ?) returning id", org, site, st, gerantId);
        ok(put(gerant, "/api/places/trench-settings", change("", sizes("0.80", ""))));
        String books = ok(get(gerant, "/api/places/trench-settings?projectId=" + site));
        assertThat(num(books, "$[0].sizes.widthMin")).isEqualByComparingTo("0.80");
        assertThat(JsonPath.<List<Object>>read(books, "$[?(@.contractId == '" + contract + "')].sizes.widthMin")).hasSize(1).first().satisfies(v -> assertThat(new BigDecimal(v.toString())).as("copied when it was made").isEqualByComparingTo("0.70"));
        assertThat(two(trench(gerant, "what=PLAN"), "DIG")).isEqualTo("128.00");
        assertThat(two(trench(gerant, "what=PLAN&book=" + contract), "DIG")).isEqualTo("112.00");
        ok(put(gerant, "/api/places/trench-settings", change(",\"book\":\"" + contract + "\"", sizes("0.60", ""))));
        assertThat(two(trench(gerant, "what=PLAN&book=" + contract), "DIG")).isEqualTo("96.00");
        assertThat(two(trench(gerant, "what=PLAN"), "DIG")).as("the company did not change").isEqualTo("128.00");
        for (String bad : List.of(sizes("0.05", ""), sizes("0.605", ""), sizes("0.60", "").replace("\"M3\"", "\"KM\""), sizes("0.60", "").replace("\"ROCK\"", "\"MOON\""))) assertThat(put(gerant, "/api/places/trench-settings", change("", bad)).statusCode()).as(bad).isEqualTo(400);
    }

    @Test
    void whoSeesWhat() {
        plan(EXAMPLE);
        UUID st = party("SUB", "ST-A");
        UUID contract = id("insert into sub_contract (org_id, reference, title, project_id, party_id, created_by) values (?, 'CT-1', 'Pose', ?, ?, ?) returning id", org, site, st, gerantId);
        String address = "/api/places/lines/" + line + "/trench", settings = "/api/places/trench-settings", chief = member("CHEF_CHANTIER", site);
        assertThat(get(chief, address).statusCode()).isEqualTo(200);
        assertThat(get(chief, address + "?book=" + contract).statusCode()).as("a contract that this person does not read").isEqualTo(404);
        assertThat(ok(get(chief, settings + "?projectId=" + site))).doesNotContain("ST-A");
        assertThat(put(chief, settings, change("", sizes("0.70", ""))).statusCode()).isEqualTo(403);
        assertThat(put(boss, settings, change("", sizes("0.70", ""))).statusCode()).as("writes a contract, does not keep the settings of the company").isEqualTo(403);
        assertThat(get(member("CONDUCTEUR", otherSite), address).statusCode()).isEqualTo(404);
        assertThat(get(stranger(), address).statusCode()).isEqualTo(404);
        assertThat(get(stranger(), settings + "?projectId=" + site).statusCode()).isEqualTo(404);
        assertThat(get(member("COMPTABLE_EXT", site), address).statusCode()).isEqualTo(403);
    }
}
