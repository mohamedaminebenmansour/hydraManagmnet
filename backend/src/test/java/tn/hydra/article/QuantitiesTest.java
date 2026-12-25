package tn.hydra.article;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.ServerTest;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T158 (docs/modules/project/quantites.md): each column is the one of its own page, and a gap has words. Invented data only. */
class QuantitiesTest extends ServerTest {

    private final LocalDate today = LocalDate.now(ZoneId.of("Africa/Tunis"));
    private UUID gerant, site, pipe, trench, contract, market, version;

    @BeforeEach
    void data() {
        gerant = company("SOC-A");
        site = project("PRJ-A", gerant);
        pipe = id("insert into project_article (org_id, project_id) values (?, ?) returning id", org, site);
        trench = id("insert into project_article (org_id, project_id) values (?, ?) returning id", org, site);
        version = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'V1', 'ACTIVE') returning id", org, site);
        line("101", "Pose PEHD", "ML", "2000", "20", pipe);
        line("102", "Tranchée", "M3", "900", "5", trench);
        contract = contract("ST-A", "CT-1");
        work(contract, 1, "Pose PEHD", "ml", "12", pipe, "1000");
        UUID client = id("insert into party (org_id, type, name) values (?, 'OTHER', 'MO-A') returning id", org);
        market = id("insert into mkt_market (org_id, project_id, party_id, reference, vat_rate, retention_rate, retention_base, rs_rate, vat_withholding_rate, advance_amount, advance_recovery_rate, created_by)"
                + " values (?, ?, ?, 'M-1', 19, 10, 'TTC', 1, 25, 0, 0, ?) returning id", org, site, client, gerant);
    }

    private void line(String no, String name, String unit, String quantity, String price, UUID article) {
        jdbc.update("""
                insert into bordereau_line (org_id, version_id, section_path, article_no, sort_order, designation, unit_raw, unit, quantity, unit_price, article_id)
                values (?, ?, array['Lot 1'], ?, ?::int, ?, ?, ?, ?::numeric, ?::numeric, ?)
                """, org, version, no, no, name, unit, unit, quantity, price, article);
    }

    private UUID contract(String party, String reference) {
        UUID st = id("insert into party (org_id, type, name) values (?, 'SUB', ?) returning id", org, party);
        return id("insert into sub_contract (org_id, reference, title, project_id, party_id, created_by) values (?, ?, 'Pose', ?, ?, ?) returning id", org, reference, site, st, gerant);
    }

    /** One line of a contract, and what its validated attachement says. */
    private void work(UUID of, int position, String name, String unit, String price, UUID article, String done) {
        UUID l = id("insert into sub_contract_line (org_id, contract_id, position, designation, unit, quantity, unit_price, created_by, article_id) values (?, ?, ?, ?, ?, 5000, ?::numeric, ?, ?) returning id",
                org, of, position, name, unit, price, gerant, article);
        List<UUID> open = jdbc.queryForList("select id from sub_attachment where contract_id = ? and status = 'DRAFT'", UUID.class, of);
        UUID a = open.isEmpty() ? id("insert into sub_attachment (org_id, contract_id, number, period_end, created_by) values (?, ?, (select coalesce(max(number), 0) + 1 from sub_attachment where contract_id = ?), ?, ?) returning id",
                org, of, of, today, gerant) : open.getFirst();
        jdbc.update("insert into sub_attachment_line (org_id, attachment_id, contract_line_id, quantity) values (?, ?, ?, ?::numeric)", org, a, l, done);
        jdbc.update("update sub_attachment set status = 'VALIDATED', validated_by = ?, validated_at = now() where id = ?", gerant, a);
    }

    private void bill(String session, String quantity) {
        String made = ok(post(session, "/api/markets/" + market + "/decomptes", "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"key\":\"" + pipe + "\",\"quantity\":" + quantity + "}]}"));
        ok(post(session, "/api/markets/decomptes/" + jdbc.queryForObject("select id from mkt_decompte where market_id = ? and status = 'DRAFT'", UUID.class, market) + "/issue",
                "{\"version\":0,\"reason\":\"Quantités mesurées avec le client\"}"));
        assertThat(made).isNotBlank();
    }

    private void accepted(String session, UUID article, String quantity, UUID by) {
        UUID work = UUID.randomUUID();
        ok(form(member("CHEF_CHANTIER", site), "/api/site-days", "sheet", "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + site + "\",\"day\":\"" + today
                + "\",\"version\":null,\"lines\":[{\"kind\":\"PEOPLE\",\"name\":\"Maçon\",\"quantity\":2,\"hours\":8}],\"works\":[{\"id\":\"" + work + "\",\"articleId\":\"" + article + "\",\"quantity\":" + quantity + "}]}",
                "files", "image/png", 0));
        ok(post(session, "/api/field-entries/" + work + "/accept", "{\"work\":{\"articleKey\":\"" + article + "\",\"quantity\":" + quantity + (by == null ? "" : ",\"contractId\":\"" + by + "\"") + "}}"));
    }

    private String page() { return "/api/projects/" + site + "/quantities"; }

    private static double n(String json, String path) { return JsonPath.<Number>read(json, path).doubleValue(); }

    private static List<String> words(String json, int row) { return JsonPath.read(json, "$.rows[" + row + "].gaps[*].text"); }

    /** The « Done » of the step: he is owed 1 000 m, the client is billed 900, and each total is the one of the page it comes from. */
    @Test
    void eachColumn_isTheOneOfItsPage_andTheGapHasWords() {
        String owner = signIn(gerant);
        accepted(owner, pipe, "1050", contract);
        bill(owner, "900");
        work(contract, 2, "Nettoyage du site", "u", "50", null, "3");

        String all = ok(get(owner, page()));
        String market = ok(get(owner, "/api/markets/" + this.market)), his = ok(get(owner, "/api/subcontracts/" + contract)), article = ok(get(owner, "/api/projects/" + site + "/articles/" + pipe));
        assertThat(n(all, "$.totals.planned")).isEqualTo(44500).isEqualTo(n(market, "$.account.marketHt"));
        assertThat(n(all, "$.totals.billed")).isEqualTo(18000).isEqualTo(n(market, "$.account.worksHt"));
        assertThat(n(all, "$.totals.due")).isEqualTo(12150).isEqualTo(n(his, "$.account.works"));
        assertThat(n(all, "$.rows[0].done")).isEqualTo(1050).isEqualTo(n(article, "$.laid.quantity"));
        assertThat(n(all, "$.rows[0].billed")).isEqualTo(900).isEqualTo(n(article, "$.billed.quantity"));
        assertThat(n(all, "$.rows[0].due")).isEqualTo(1000).isEqualTo(n(article, "$.contracts[0].done"));
        assertThat(words(all, 0)).containsExactly("Dû à ST-A, pas facturé au client : 100 ml.", "Fait et accepté, pas facturé au client : 150 ml.", "Fait par ST-A, pas dans son attachement : 50 ml.");
        assertThat(JsonPath.<List<String>>read(all, "$.rows[0].gaps[*].open")).containsExactly("DECOMPTE", "DECOMPTE", "ATTACHEMENT");
        assertThat(words(all, 1)).isEmpty();
        assertThat(JsonPath.<Object>read(all, "$.rows[2].articleId")).isNull();
        assertThat(words(all, 2).getFirst()).contains("n'a pas d'article");
        // The page of the article says the same sentences.
        assertThat(words(ok(get(owner, page() + "?articleId=" + pipe)), 0)).isEqualTo(words(all, 0));
        assertThat(get(owner, page() + "/export").statusCode()).isEqualTo(200);
    }

    /** TQ5, TQ6: HYDRA accuses nobody when two works share an article. */
    @Test
    void whatCannotBeCompared_isSaid_notGuessed() {
        String owner = signIn(gerant);
        bill(owner, "1200");
        assertThat(words(ok(get(owner, page())), 0)).as("no quantity accepted on site: no gap about the site").isEmpty();
        UUID second = contract("ST-B", "CT-2");
        work(second, 1, "Pose PEHD", "ml", "11", pipe, "400");
        assertThat(words(ok(get(owner, page())), 0)).containsExactly("ST-A et ST-B : 1 400 ml dus en tout, 1 200 ml facturés. Se partagent-ils le travail, ou font-ils deux travaux différents ?".replace("1 ", "1\u202f"));
        work(second, 2, "Fouille", "m3", "4", pipe, "100");
        String two = ok(get(owner, page()));
        assertThat(words(two, 0)).singleElement().asString().contains("ST-B").contains("ne compare pas");
        assertThat(JsonPath.<Object>read(two, "$.rows[0].due")).isNull();
        assertThat(n(two, "$.totals.due")).as("its amount is counted all the same").isEqualTo(12000 + 4400 + 400);
    }

    @Test
    void aLumpSum_isNotSaidMissingOnSite() {
        java.math.BigDecimal one = java.math.BigDecimal.ONE, none = java.math.BigDecimal.ZERO;
        assertThat(QuantityGaps.of(new QuantityGaps.Facts("FORFAIT", one, none, List.of(), one, null, null, false))).isEmpty();
        assertThat(QuantityGaps.of(new QuantityGaps.Facts("U", one, none, List.of(), one, null, null, false))).extracting(QuantityGaps.Gap::kind).containsExactly("BILLED_NOT_SEEN");
    }

    /** TQ2: a column without its right is absent, with its gaps; who has none of the rights is refused. */
    @Test
    void eachColumn_needsItsRight() {
        bill(signIn(gerant), "900");
        String chef = ok(get(member("CHEF_CHANTIER", site), page()));
        assertThat(JsonPath.<Boolean>read(chef, "$.seesBilled")).isFalse();
        assertThat(JsonPath.<Object>read(chef, "$.rows[0].billed")).isNull();
        assertThat(JsonPath.<Object>read(chef, "$.rows[0].plannedAmount")).isNull();
        assertThat(JsonPath.<Object>read(chef, "$.totals.billed")).isNull();
        assertThat(chef).doesNotContain("pas facturé");
        refused(get(member("SOUS_TRAITANT", site), page()), 403, "");
        refused(get(member("CONDUCTEUR", project("PRJ-B", gerant)), page()), 409, "PROJECT_NOT_FOUND");
        company("SOC-B");
        refused(get(signIn(user(null, true)), page()), 409, "PROJECT_NOT_FOUND");
    }
}
