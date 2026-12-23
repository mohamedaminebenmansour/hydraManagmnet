package tn.hydra.project.article;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import tn.hydra.support.TestCompany;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.refused;

/** T91 (docs/modules/project/articles-a-la-main.md): one article added, removed, priced or stopped by hand. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class ArticleHandTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private String owner;
    private String base;
    private String market;
    private UUID v1;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        owner = co.signIn(co.gerant);
        base = "/api/projects/" + co.site + "/bordereau";
        v1 = co.id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'Initial', 'ACTIVE') returning id", co.org, co.site);
        line("Série 100", "101", 1, "Pose PEHD DN110", "ML", 1000, 20);
        line("Série 100", "102", 2, "Regard", "U", 10, 500);
        line("Série 200", "201", 3, "Terrassement", "M3", 1000, 25);
        UUID client = co.id("insert into party (org_id, type, name) values (?, 'OTHER', 'MO-A') returning id", co.org);
        market = JsonPath.read(ok(co.post(owner, "/api/markets", "{\"projectId\":\"" + co.site + "\",\"partyId\":\"" + client + "\",\"reference\":\"M-1\"}")), "$.id");
    }

    /** From the active version: it does not move, a draft is prepared once, the line goes at the end of its series. */
    @Test
    void anArticleIsAdded_inADraft_thenActivated() {
        String page = ok(co.get(owner, hand(v1)));
        assertThat(JsonPath.<List<String>>read(page, "$.sections[*].nextNo")).containsExactly("103", "202");
        assertThat(num(page, "$.change.amount")).isEqualByComparingTo("50000");

        String r = ok(add(v1, "Série 100", "FORGOTTEN", false, article("103", "Vanne DN110", "u", "2", "1500")));
        String draft = JsonPath.read(r, "$.versionId");
        assertThat(JsonPath.<Boolean>read(r, "$.prepared")).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from bordereau_line where version_id = ?", Integer.class, v1)).isEqualTo(3);
        String again = ok(add(v1, "Série 300", "AMENDMENT", false, article("301", "Essais", "forfait", "1", "7000")));
        assertThat(JsonPath.<String>read(again, "$.versionId")).as("the same draft").isEqualTo(draft);
        assertThat(JsonPath.<Boolean>read(again, "$.prepared")).isFalse();
        assertThat(jdbc.queryForList("select designation from bordereau_line where version_id = ?::uuid order by sort_order", String.class, draft))
                .containsExactly("Pose PEHD DN110", "Regard", "Vanne DN110", "Terrassement", "Essais");
        assertThat(jdbc.queryForObject("select unit from bordereau_line where version_id = ?::uuid and article_no = '103'", String.class, draft)).isEqualTo("U");

        page = ok(co.get(owner, hand(UUID.fromString(draft))));
        assertThat(JsonPath.<Integer>read(page, "$.change.added")).isEqualTo(2);
        assertThat(num(page, "$.change.before")).isEqualByComparingTo("50000");
        assertThat(num(page, "$.change.amount")).isEqualByComparingTo("60000");
        assertThat(num(page, "$.change.percent")).isEqualByComparingTo("20");
        assertThat(JsonPath.<Boolean>read(page, "$.change.over")).isTrue();
        ok(co.put(owner, base + "/limit", "{\"percent\":25}"));
        assertThat(JsonPath.<Boolean>read(ok(co.get(owner, hand(UUID.fromString(draft)))), "$.change.over")).isFalse();
        ok(co.put(owner, base + "/limit", "{\"percent\":null}"));
        refused(co.put(owner, base + "/limit", "{\"percent\":-1}"), 400, "AMENDMENT_LIMIT");

        ok(co.post(owner, base + "/versions/" + draft + "/activate", "{}"));
        assertThat(num(ok(co.get(owner, "/api/markets/" + market)), "$.account.marketHt")).isEqualByComparingTo("60000");
        refused(add(v1, "Série 100", "FORGOTTEN", false, article("104", "Trop tard", "u", "1", "1")), 409, "VERSION_ARCHIVED");
    }

    /** The price the client has not signed is chosen on site and billed with a warning, but it is not in the market; signing it brings it in. */
    @Test
    void aProvisionalPrice_staysApart_untilItIsSigned() {
        String draft = JsonPath.read(ok(add(v1, "Série 200", "NEW_PRICE", true, article("202", "Rocher", "m3", "100", "60"))), "$.versionId");
        ok(co.post(owner, base + "/versions/" + draft + "/activate", "{}"));
        String m = ok(co.get(owner, "/api/markets/" + market));
        assertThat(num(m, "$.account.marketHt")).isEqualByComparingTo("50000");
        assertThat(JsonPath.<List<Boolean>>read(m, "$.lines[*].provisional")).containsExactly(false, false, false, true);
        assertThat(JsonPath.<List<String>>read(m, "$.checks[*].code")).containsExactly("PRICE_PROVISIONAL");
        assertThat(jdbc.queryForObject("select sum(amount) from bordereau_article where project_id = ?", BigDecimal.class, co.site)).as("the costs say the same").isEqualByComparingTo("50000");
        String page = ok(co.get(owner, hand(UUID.fromString(draft))));
        assertThat(num(page, "$.change.provisionalAmount")).isEqualByComparingTo("6000");

        // A copy keeps the mark; then the client signs another price.
        UUID rock = lineOf(draft, "Rocher");
        String next = JsonPath.read(ok(co.post(owner, base + "/hand/price", "{\"versionId\":\"" + draft + "\",\"lineId\":\"" + rock + "\",\"unitPrice\":55,\"provisional\":false}")), "$.versionId");
        assertThat(next).isNotEqualTo(draft);
        assertThat(jdbc.queryForObject("select provisional from bordereau_line where id = ?", Boolean.class, rock)).as("the active version does not move").isTrue();
        ok(co.post(owner, base + "/versions/" + next + "/activate", "{}"));
        assertThat(num(ok(co.get(owner, "/api/markets/" + market)), "$.account.marketHt")).isEqualByComparingTo("55500");
        refused(co.post(owner, base + "/hand/price", "{\"versionId\":\"" + next + "\",\"lineId\":\"" + lineOf(next, "Rocher") + "\",\"provisional\":false}"), 400, "ARTICLE_PRICE");
    }

    /** Never used: out of the next version. Used: refused with what is recorded, then stopped: no longer offered, still billed, and it can start again. */
    @Test
    void aUsedArticle_isStopped_neverDeleted() {
        String r = ok(remove(v1, lineOf(v1, "Regard")));
        String draft = JsonPath.read(r, "$.versionId");
        assertThat(jdbc.queryForList("select designation from bordereau_line where version_id = ?::uuid order by sort_order", String.class, draft)).containsExactly("Pose PEHD DN110", "Terrassement");
        assertThat(jdbc.queryForObject("select count(*) from bordereau_line where version_id = ?", Integer.class, v1)).isEqualTo(3);

        UUID pipe = articleOf("Pose PEHD DN110");
        bill(pipe, "600");
        var no = remove(v1, lineOf(v1, "Pose PEHD DN110"));
        refused(no, 409, "ARTICLE_USED");
        assertThat(no.body()).contains("600 ML décomptés");
        refused(co.put(owner, base + "/versions/" + draft + "/lines/" + lineOf(draft, "Pose PEHD DN110"), "{\"quantity\":500}"), 409, "QUANTITY_BELOW_BILLED");
        ok(co.put(owner, base + "/versions/" + draft + "/lines/" + lineOf(draft, "Pose PEHD DN110"), "{\"quantity\":600}"));

        refused(co.post(owner, base + "/articles/" + pipe + "/stop", "{\"reason\":\" \"}"), 400, "ARTICLE_STOP_REASON");
        ok(co.post(owner, base + "/articles/" + pipe + "/stop", "{\"reason\":\"Supprimé par le client\"}"));
        String page = ok(co.get(owner, hand(v1)));
        assertThat(JsonPath.<List<String>>read(page, "$.marks[?(@.articleId=='" + pipe + "')].stopReason")).containsExactly("Supprimé par le client");
        assertThat(JsonPath.<List<String>>read(ok(co.get(owner, base + "/articles")), "$[*].designation")).containsExactly("Regard", "Terrassement");
        refused(co.post(owner, "/api/subcontracts", contract(pipe)), 409, "ARTICLE_STOPPED");
        bill(pipe, "50");          // what was done before the stop is still billed
        ok(co.post(owner, base + "/articles/" + pipe + "/resume", "{}"));
        ok(co.post(owner, "/api/subcontracts", contract(pipe)));
    }

    /** A cost written before the stop can be saved again; a new one is refused. */
    @Test
    void aCostAlreadyOnAStoppedArticle_staysSavable() {
        UUID pipe = articleOf("Pose PEHD DN110");
        String[] pay = {co.sendPayment(owner, "100.000").toString(), co.sendPayment(owner, "101.000").toString()};
        String key = "{\"shares\":[{\"projectId\":\"" + co.site + "\",\"place\":\"LOT\",\"lot\":\"Série 100\",\"articleKey\":\"" + pipe + "\",\"nature\":\"MATERIAUX\",\"percent\":100}]}";
        ok(co.put(owner, "/api/costs/key/MOVEMENT/" + pay[0], key));
        ok(co.post(owner, base + "/articles/" + pipe + "/stop", "{\"reason\":\"Fini\"}"));
        ok(co.put(owner, "/api/costs/key/MOVEMENT/" + pay[0], key));
        refused(co.put(owner, "/api/costs/key/MOVEMENT/" + pay[1], key), 409, "ARTICLE_STOPPED");
    }

    @Test
    void wrongEntries_areSaidInWords_andNothingIsSaved() {
        refused(add(v1, "", "FORGOTTEN", false, article("1", "X", "u", "1", "1")), 400, "ARTICLE_SECTION");
        refused(add(v1, "Série 100", "OTHER", false, article("1", "X", "u", "1", "1")), 400, "ARTICLE_REASON");
        refused(add(v1, "Série 100", "FORGOTTEN", false, article("1", "X", "u", "1", null)), 400, "ARTICLE_PRICE");
        refused(add(v1, "Série 100", "FORGOTTEN", false, article("1", "X", "u", "-1", "1")), 400, "ARTICLE_AMOUNT");
        refused(add(v1, "Série 100", "FORGOTTEN", false, article("1", "X", "u", "1", "1") + "," + article("2", " ", "u", "1", "1")), 400, "ARTICLE_NAME");
        assertThat(jdbc.queryForObject("select count(*) from bordereau_version where project_id = ?", Integer.class, co.site)).as("no empty draft left").isEqualTo(1);
        ok(add(v1, "Série 100", "NEW_PRICE", true, article(null, "Prix à fixer", "u", "1", null)));
    }

    /** No bordereau yet: the first article makes it. */
    @Test
    void aChantierWithoutBordereau_startsByHand() {
        UUID other = co.id("insert into project (org_id, name, created_by) values (?, 'PRJ-B', ?) returning id", co.org, co.gerant);
        String r = ok(co.post(owner, "/api/projects/" + other + "/bordereau/hand/add", "{\"versionId\":null,\"section\":[\"Série 1\"],\"reason\":\"FORGOTTEN\",\"provisional\":false,\"lines\":["
                + article("1", "Fouille", "m3", "10", "5") + "]}"));
        assertThat(JsonPath.<String>read(r, "$.label")).isEqualTo("Bordereau saisi à la main");
    }

    @Test
    void onlyWhoWritesTheChantier_changesIt_andAnotherCompanySeesNothing() {
        String chef = co.signIn(co.member("CHEF_CHANTIER"));
        UUID regard = lineOf(v1, "Regard"), article = articleOf("Regard");
        assertThat(co.get(chef, hand(v1)).statusCode()).isEqualTo(200);
        String line = "{\"versionId\":\"" + v1 + "\",\"lineId\":\"" + regard + "\",\"unitPrice\":1,\"provisional\":false}";
        for (String path : List.of("/hand/read", "/hand/add", "/hand/remove", "/hand/price", "/articles/" + article + "/stop", "/articles/" + article + "/resume")) {
            assertThat(co.post(chef, base + path, line).statusCode()).as(path).isEqualTo(403);
        }
        assertThat(co.put(chef, base + "/limit", "{\"percent\":5}").statusCode()).isEqualTo(403);

        TestCompany b = new TestCompany(jdbc, encoder, port);
        String stranger = b.signIn(b.gerant);
        assertThat(b.get(stranger, hand(v1)).statusCode()).as("nothing is read").isIn(403, 404, 409);
        assertThat(b.post(stranger, base + "/hand/remove", line).statusCode()).as("the chantier does not exist for them").isIn(403, 404, 409);
        assertThat(jdbc.queryForObject("select count(*) from bordereau_version where project_id = ?", Integer.class, co.site)).isEqualTo(1);
        assertThat(b.post(stranger, "/api/projects/" + b.site + "/bordereau/hand/remove", line).statusCode()).isEqualTo(409);
        assertThat(b.post(stranger, "/api/projects/" + b.site + "/bordereau/articles/" + article + "/stop", "{\"reason\":\"Non\"}").statusCode()).isEqualTo(400);
    }

    @Test
    void pastedLines_areRead_notSaved() {
        String rows = ok(co.post(owner, base + "/hand/read", "{\"text\":\"103\\tVanne\\tu\\t2\\t1 500,000\"}"));
        assertThat(JsonPath.<String>read(rows, "$[0].designation")).isEqualTo("Vanne");
        assertThat(num(rows, "$[0].unitPrice")).isEqualByComparingTo("1500");
    }

    // ---- helpers ----

    private String hand(UUID version) { return base + "/versions/" + version + "/hand"; }

    private java.net.http.HttpResponse<String> add(UUID version, String section, String reason, boolean provisional, String lines) {
        return co.post(owner, base + "/hand/add", "{\"versionId\":\"" + version + "\",\"section\":[\"" + section + "\"],\"reason\":\"" + reason + "\",\"provisional\":" + provisional
                + ",\"lines\":[" + lines + "]}");
    }

    private java.net.http.HttpResponse<String> remove(UUID version, UUID line) {
        return co.post(owner, base + "/hand/remove", "{\"versionId\":\"" + version + "\",\"lineId\":\"" + line + "\"}");
    }

    private static String article(String no, String name, String unit, String quantity, String price) {
        return "{\"articleNo\":" + (no == null ? "null" : "\"" + no + "\"") + ",\"designation\":\"" + name + "\",\"unit\":\"" + unit + "\",\"quantity\":" + quantity + ",\"unitPrice\":" + price + "}";
    }

    private void line(String section, String no, int order, String name, String unit, int quantity, int price) {
        co.id("insert into bordereau_line (org_id, version_id, section_path, article_no, sort_order, designation, unit_raw, unit, quantity, unit_price) "
                + "values (?, ?, array[?], ?, ?, ?, ?, ?, ?, ?) returning id", co.org, v1, section, no, order, name, unit, unit, quantity, price);
    }

    private UUID lineOf(Object version, String name) { return co.id("select id from bordereau_line where version_id = ?::uuid and designation = ?", version.toString(), name); }

    private UUID articleOf(String name) { return co.id("select article_id from bordereau_line where version_id = ? and designation = ?", v1, name); }

    private void bill(UUID article, String quantity) {
        String d = JsonPath.read(ok(co.post(owner, "/api/markets/" + market + "/decomptes", "{\"periodEnd\":\"" + LocalDate.now().minusDays(10) + "\",\"lines\":[{\"key\":\"" + article
                + "\",\"quantity\":" + quantity + "}]}")), "$.id");
        ok(co.post(owner, "/api/markets/decomptes/" + d + "/issue", "{\"version\":0}"));
    }

    private String contract(UUID article) {
        UUID sub = co.id("insert into party (org_id, type, name) values (?, 'SUB', ?) returning id", co.org, "ST-1 " + UUID.randomUUID());
        return "{\"reference\":\"C-1\",\"title\":\"Pose\",\"projectId\":\"" + co.site + "\",\"partyId\":\"" + sub + "\",\"priceBasis\":\"HT\",\"supplyRule\":\"DEDUCT\","
                + "\"lines\":[{\"designation\":\"Pose tube\",\"unit\":\"ML\",\"quantity\":1000,\"unitPrice\":8,\"articleId\":\"" + article + "\"}]}";
    }

    private static BigDecimal num(String json, String path) { return new BigDecimal(JsonPath.<Object>read(json, path).toString()); }
}
