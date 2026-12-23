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

/** T87 (docs/modules/project/identite-article.md): a renamed article keeps its history on the site, in the market, in the costs and in the subcontract. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class ArticleIdentityTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private String owner;
    private String base;
    private String market;
    private final LocalDate today = LocalDate.now();

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        owner = co.signIn(co.gerant);
        base = "/api/projects/" + co.site + "/bordereau";
        UUID v1 = version(1, "ACTIVE");
        line(v1, "Lot 1", "1", 1, "Pose PEHD DN110", "ML", 1000, 20);
        line(v1, "Lot 1", "2", 2, "Regard", "U", 10, 500);
        line(v1, "Lot 2", "1", 3, "Terrassement", "M3", 300, 8);
        jdbc.update("insert into bordereau_line (org_id, version_id, section_path, sort_order, designation) values (?, ?, array['Lot 2'], 4, 'Un titre')", co.org, v1);
        UUID client = co.id("insert into party (org_id, type, name) values (?, 'OTHER', 'MO-A') returning id", co.org);
        market = JsonPath.read(ok(co.post(owner, "/api/markets", "{\"projectId\":\"" + co.site + "\",\"partyId\":\"" + client + "\",\"reference\":\"M-1\",\"vatRate\":19,"
                + "\"retentionRate\":10,\"retentionBase\":\"TTC\",\"rsRate\":1.5,\"vatWithholdingRate\":25,\"advanceAmount\":0,\"advanceRecoveryRate\":0}")), "$.id");
    }

    /** The whole chain: billed, laid, spent and given to ST-1 under the old name, then the bordereau comes back from Excel with other words. */
    @Test
    void aRenamedArticle_keepsItsHistoryEverywhere() {
        UUID pipe = article("Pose PEHD DN110");
        bill(pipe, "600");
        laid(pipe, "650");
        String contract = subcontract(pipe);
        jdbc.update("insert into cost_key (org_id, movement_id, project_id, place, lot, article_key, article_label, nature, percent, created_by) "
                + "select ?, id, ?, 'LOT', 'Lot 1', ?, '1 — Pose PEHD DN110', 'MATERIAUX', 100, ? from cash_movement where org_id = ? limit 1", co.org, co.site, pipe.toString(), co.gerant, co.org);

        UUID v2 = version(2, "DRAFT");
        UUID renamed = line(v2, "Lot 1", "1", 1, "Pose PEHD DN 110", "ML", 1000, 20);
        line(v2, "Lot 1", "2", 2, "REGARD ", "U", 10, 500);
        line(v2, "Lot 2", "1", 3, "Terrassement", "M3", 300, 8);
        String page = ok(co.get(owner, base + "/versions/" + v2 + "/articles"));
        assertThat(JsonPath.<Integer>read(page, "$.toConfirm")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(page, "$.blocking")).isEqualTo(1);
        assertThat(JsonPath.<List<String>>read(page, "$.lines[*].designation")).as("capitals and spaces around: no question").containsExactly("Pose PEHD DN 110");
        assertThat(JsonPath.<Boolean>read(page, "$.lines[0].sure")).isTrue();
        assertThat(num(page, "$.missing[0].uses.billed")).isEqualByComparingTo("600");
        assertThat(num(page, "$.missing[0].uses.laid")).isEqualByComparingTo("650");
        assertThat(JsonPath.<Integer>read(page, "$.missing[0].uses.expenses")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(page, "$.missing[0].uses.contracts")).isEqualTo(1);

        refused(co.post(owner, base + "/versions/" + v2 + "/activate", "{}"), 409, "ARTICLES_TO_CONFIRM");
        page = ok(co.put(owner, base + "/versions/" + v2 + "/articles", "[{\"lineId\":\"" + renamed + "\",\"articleId\":\"" + pipe + "\"}]"));
        assertThat(JsonPath.<String>read(page, "$.lines[0].state")).isEqualTo("LINKED");
        assertThat(JsonPath.<String>read(page, "$.lines[0].was")).isEqualTo("1 — Pose PEHD DN110");
        assertThat(JsonPath.<List<Object>>read(page, "$.missing")).isEmpty();
        ok(co.post(owner, base + "/versions/" + v2 + "/activate", "{}"));

        String m = ok(co.get(owner, "/api/markets/" + market));
        assertThat(JsonPath.<List<String>>read(m, "$.lines[*].designation")).containsExactly("Pose PEHD DN 110", "REGARD ", "Terrassement");
        assertThat(num(m, "$.lines[0].done")).isEqualByComparingTo("600");
        assertThat(JsonPath.<List<Object>>read(m, "$.checks")).as("600 billed, 650 laid under the old name").isEmpty();
        assertThat(jdbc.queryForObject("select sum(w.done_quantity) from site_work_done w join bordereau_article b on b.project_id = w.project_id and b.article_key = w.article_key "
                + "where b.project_id = ? and b.article_label = '1 — Pose PEHD DN 110'", BigDecimal.class, co.site)).isEqualByComparingTo("650");
        assertThat(JsonPath.<String>read(ok(co.get(owner, "/api/subcontracts/" + contract)), "$.lines[0].article")).isEqualTo("1 — Pose PEHD DN 110");
        assertThat(JsonPath.<List<String>>read(ok(co.get(owner, base + "/compare?old=" + of(1) + "&neu=" + v2)), "$[*].change")).as("the last one is the title").containsExactly("RENAMED", "RENAMED", "REMOVED");
    }

    /** « Un autre article »: the old one keeps its history alone, and the market says it left the bordereau. */
    @Test
    void anotherArticle_startsFromZero() {
        UUID pipe = article("Pose PEHD DN110");
        bill(pipe, "600");
        UUID v2 = version(2, "DRAFT");
        UUID other = line(v2, "Lot 1", "1", 1, "Pose fonte DN150", "ML", 1000, 60);
        assertThat(JsonPath.<Boolean>read(ok(co.get(owner, base + "/versions/" + v2 + "/articles")), "$.lines[0].sure")).as("only the number is the same").isFalse();
        String page = ok(co.put(owner, base + "/versions/" + v2 + "/articles", "[{\"lineId\":\"" + other + "\",\"articleId\":null}]"));
        assertThat(JsonPath.<String>read(page, "$.lines[0].state")).isEqualTo("SEPARATE");
        assertThat(JsonPath.<Integer>read(page, "$.blocking")).isZero();
        ok(co.post(owner, base + "/versions/" + v2 + "/activate", "{}"));
        String m = ok(co.get(owner, "/api/markets/" + market));
        assertThat(num(m, "$.lines[0].done")).isEqualByComparingTo("0");
        assertThat(JsonPath.<List<Boolean>>read(m, "$.lines[*].gone")).containsExactly(false, true);
        assertThat(JsonPath.<List<String>>read(m, "$.checks[*].code")).contains("ARTICLE_GONE");
    }

    /** A copy of the active version keeps every identity: renaming a line there asks nothing. */
    @Test
    void aCopy_thenARename_asksNothing() {
        UUID pipe = article("Pose PEHD DN110");
        bill(pipe, "600");
        String v2 = JsonPath.read(ok(co.post(owner, base + "/versions", "{\"label\":\"Avenant 1\"}")), "$.id");
        UUID line = co.id("select id from bordereau_line where version_id = ?::uuid and article_id = ?", v2, pipe);
        ok(co.put(owner, base + "/versions/" + v2 + "/lines/" + line, "{\"articleNo\":\"1 bis\",\"designation\":\"Pose tube DN110\"}"));
        String page = ok(co.get(owner, base + "/versions/" + v2 + "/articles"));
        assertThat(JsonPath.<List<Object>>read(page, "$.lines")).isEmpty();
        assertThat(JsonPath.<List<Object>>read(page, "$.missing")).isEmpty();
        ok(co.post(owner, base + "/versions/" + v2 + "/activate", "{}"));
        assertThat(num(ok(co.get(owner, "/api/markets/" + market)), "$.lines[0].done")).isEqualByComparingTo("600");
    }

    /** The same file imported twice: the first draft proves nothing, the second is asked too. */
    @Test
    void aSecondDraft_isAskedToo() {
        bill(article("Pose PEHD DN110"), "600");
        for (int n = 2; n <= 3; n++) {
            UUID v = version(n, "DRAFT");
            line(v, "Lot 1", "1", 1, "Pose PEHD DN 110", "ML", 1000, 20);
            assertThat(JsonPath.<Integer>read(ok(co.get(owner, base + "/versions/" + v + "/articles")), "$.blocking")).as("version " + n).isEqualTo(1);
        }
    }

    /** The same number and the same name in two sections are two articles, each with its price. */
    @Test
    void theSameWordsInTwoSections_areTwoArticles() {
        UUID v2 = version(2, "DRAFT");
        line(v2, "Lot 1", "1", 1, "Terrassement", "M3", 100, 8);
        line(v2, "Lot 2", "1", 2, "Terrassement", "M3", 100, 12);
        jdbc.update("update bordereau_version set status = 'ARCHIVED' where id = ?", of(1));
        jdbc.update("update bordereau_version set status = 'ACTIVE' where id = ?", v2);
        String m = ok(co.get(owner, "/api/markets/" + market));
        assertThat(JsonPath.<List<Object>>read(m, "$.lines")).hasSize(2);
        assertThat(num(m, "$.account.marketHt")).isEqualByComparingTo("2000");
    }

    @Test
    void whatIsRefused() {
        UUID pipe = article("Pose PEHD DN110"), chamber = article("Regard");
        bill(pipe, "600");
        UUID v2 = version(2, "DRAFT");
        UUID a = line(v2, "Lot 1", "1", 1, "Pose PEHD DN 110", "ML", 1000, 20);
        UUID b = line(v2, "Lot 1", "7", 2, "Autre chose", "ML", 10, 5);
        String url = base + "/versions/" + v2 + "/articles";
        refused(co.put(owner, url, "[]"), 400, "ARTICLE_ANSWER_EMPTY");
        refused(co.put(owner, url, "[{\"lineId\":\"" + a + "\",\"articleId\":\"" + chamber + "\"}]"), 409, "ARTICLE_UNIT_DIFFERENT");
        refused(co.put(owner, url, "[{\"lineId\":\"" + a + "\",\"articleId\":\"" + UUID.randomUUID() + "\"}]"), 400, "ARTICLE_UNKNOWN");
        refused(co.put(owner, url, "[{\"lineId\":\"" + a + "\",\"articleId\":\"" + pipe + "\"},{\"lineId\":\"" + b + "\",\"articleId\":\"" + pipe + "\"}]"), 409, "ARTICLE_ALREADY_THERE");
        assertThat(JsonPath.<Integer>read(ok(co.get(owner, url)), "$.toConfirm")).as("all or nothing").isEqualTo(1);
        refused(co.put(owner, base + "/versions/" + of(1) + "/articles", "[{\"lineId\":\"" + a + "\",\"articleId\":null}]"), 409, "LINE_NOT_FOUND");
        refused(co.post(owner, "/api/subcontracts", contract(UUID.randomUUID())), 400, "SUBCONTRACT_ARTICLE_UNKNOWN");

        // Rights: a member who only reads, someone outside the chantier, another company.
        String reader = co.signIn(co.member("CHEF_CHANTIER"));
        ok(co.get(reader, url));
        assertThat(co.put(reader, url, "[{\"lineId\":\"" + a + "\",\"articleId\":null}]").statusCode()).isEqualTo(403);
        assertThat(co.get(co.signIn(co.stranger()), base + "/articles").statusCode()).isIn(403, 404);
        TestCompany other = new TestCompany(jdbc, encoder, port);
        String foreign = other.signIn(other.gerant);
        assertThat(other.get(foreign, url).statusCode()).isIn(403, 404, 409);
        assertThat(other.put(foreign, url, "[{\"lineId\":\"" + a + "\",\"articleId\":null}]").statusCode()).isIn(403, 404, 409);
    }

    /** After the activation: still possible while the new article is not used, refused once it has its own history. */
    @Test
    void aForgottenLink_canStillBeMade_untilTheNewArticleIsUsed() {
        UUID pipe = article("Pose PEHD DN110");
        bill(pipe, "600");
        jdbc.update("update bordereau_version set status = 'ARCHIVED' where id = ?", of(1));
        UUID v2 = version(2, "ACTIVE");
        UUID line = line(v2, "Lot 1", "1", 1, "Pose PEHD DN 110", "ML", 1000, 20);
        String url = base + "/versions/" + v2 + "/articles", same = "[{\"lineId\":\"" + line + "\",\"articleId\":\"" + pipe + "\"}]";
        ok(co.put(owner, url, same));
        assertThat(num(ok(co.get(owner, "/api/markets/" + market)), "$.lines[0].done")).isEqualByComparingTo("600");
        refused(co.put(owner, url, "[{\"lineId\":\"" + line + "\",\"articleId\":null}]"), 409, "ARTICLE_USED");

        UUID chamber = line(v2, "Lot 1", "2", 2, "Regard béton", "U", 10, 500);
        laid(co.id("select article_id from bordereau_line where id = ?", chamber), "3");
        refused(co.put(owner, url, "[{\"lineId\":\"" + chamber + "\",\"articleId\":\"" + article("Regard") + "\"}]"), 409, "ARTICLE_USED");
    }

    // ── data ──

    private UUID version(int number, String status) {
        return co.id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, ?, 'V', ?) returning id", co.org, co.site, number, status);
    }

    private UUID of(int number) { return co.id("select id from bordereau_version where project_id = ? and version_no = ?", co.site, number); }

    private UUID line(UUID version, String section, String no, int order, String name, String unit, int quantity, int price) {
        return co.id("""
                insert into bordereau_line (org_id, version_id, section_path, article_no, sort_order, designation, unit, quantity, unit_price)
                values (?, ?, array[?], ?, ?, ?, ?, ?, ?) returning id
                """, co.org, version, section, no, order, name, unit, quantity, price);
    }

    private UUID article(String name) {
        return co.id("select l.article_id from bordereau_line l join bordereau_version v on v.id = l.version_id where v.project_id = ? and l.designation = ? limit 1", co.site, name);
    }

    private void bill(UUID article, String quantity) {
        String d = JsonPath.read(ok(co.post(owner, "/api/markets/" + market + "/decomptes", "{\"periodEnd\":\"" + today.minusDays(10) + "\",\"lines\":[{\"key\":\"" + article
                + "\",\"quantity\":" + quantity + "}]}")), "$.id");
        ok(co.post(owner, "/api/markets/decomptes/" + d + "/issue", "{\"version\":0}"));
    }

    private void laid(UUID article, String quantity) {
        jdbc.update("""
                insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, status, decided_by, decided_at, article_key, done_quantity)
                values (?, ?, ?, 'WORK', 'web', ?, now(), 'ACCEPTED', ?, now(), ?, ?::numeric)
                """, UUID.randomUUID(), co.org, co.site, co.gerant, co.gerant, article.toString(), quantity);
    }

    private String subcontract(UUID article) {
        return JsonPath.read(ok(co.post(owner, "/api/subcontracts", contract(article))), "$.id");
    }

    private String contract(UUID article) {
        UUID sub = co.id("insert into party (org_id, type, name) values (?, 'SUB', ?) returning id", co.org, "ST-1 " + UUID.randomUUID());
        return "{\"reference\":\"C-1\",\"title\":\"Pose\",\"projectId\":\"" + co.site + "\",\"partyId\":\"" + sub + "\",\"priceBasis\":\"HT\",\"supplyRule\":\"DEDUCT\","
                + "\"lines\":[{\"designation\":\"Pose tube\",\"unit\":\"ML\",\"quantity\":1000,\"unitPrice\":8,\"articleId\":\"" + article + "\"}]}";
    }

    private static BigDecimal num(String json, String path) { return new BigDecimal(JsonPath.<Object>read(json, path).toString()); }
}
