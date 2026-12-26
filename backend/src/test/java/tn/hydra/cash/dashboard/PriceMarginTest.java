package tn.hydra.cash.dashboard;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.ServerTest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T39 (docs/modules/market/marge-par-prix.md): the lines add up to the margin of the dashboard to the millime, and each price says where it loses. Invented data only. */
class PriceMarginTest extends ServerTest {

    private final LocalDate today = LocalDate.now(ZoneId.of("Africa/Tunis"));
    private UUID gerant, site, bank, version, pipe, trench, valve, market, contract;
    private String owner;

    @BeforeEach
    void data() {
        gerant = company("SOC-A");
        site = project("PRJ-A", gerant);
        bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        version = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'V1', 'ACTIVE') returning id", org, site);
        pipe = article("101", "Pose PEHD", "ML", "20");
        trench = article("102", "Tranchée", "M3", "5");
        valve = article("103", "Vanne", "U", "300");
        UUID client = id("insert into party (org_id, type, name) values (?, 'OTHER', 'MO-A') returning id", org);
        market = id("insert into mkt_market (org_id, project_id, party_id, reference, vat_rate, retention_rate, retention_base, rs_rate, vat_withholding_rate, advance_amount, advance_recovery_rate, created_by)"
                + " values (?, ?, ?, 'M-1', 19, 10, 'TTC', 1, 25, 0, 0, ?) returning id", org, site, client, gerant);
        contract = contract("ST-A", "CT-1", "HT");
        owner = signIn(gerant);
    }

    private UUID article(String no, String name, String unit, String price) {
        UUID a = id("insert into project_article (org_id, project_id) values (?, ?) returning id", org, site);
        jdbc.update("insert into bordereau_line (org_id, version_id, section_path, article_no, sort_order, designation, unit_raw, unit, quantity, unit_price, article_id) values (?, ?, array['Lot 1'], ?, ?::int, ?, ?, ?, 2000, ?::numeric, ?)",
                org, version, no, no, name, unit, unit, price, a);
        return a;
    }

    private UUID contract(String party, String reference, String basis) {
        UUID st = id("insert into party (org_id, type, name) values (?, 'SUB', ?) returning id", org, party);
        return id("insert into sub_contract (org_id, reference, title, project_id, party_id, price_basis, created_by) values (?, ?, 'Pose', ?, ?, ?, ?) returning id", org, reference, site, st, basis, gerant);
    }

    private UUID line(UUID of, UUID article, String unit, String price) {
        return id("insert into sub_contract_line (org_id, contract_id, position, designation, unit, quantity, unit_price, created_by, article_id)"
                + " values (?, ?, (select count(*) + 1 from sub_contract_line where contract_id = ?), 'Travail', ?, 1000, ?::numeric, ?, ?) returning id", org, of, of, unit, price, gerant, article);
    }

    private void done(UUID line, String quantity, LocalDate day) {
        UUID a = id("insert into sub_attachment (org_id, contract_id, number, period_end, created_by) values (?, ?, (select count(*) + 1 from sub_attachment where contract_id = ?), ?, ?) returning id",
                org, contract, contract, day, gerant);
        jdbc.update("insert into sub_attachment_line (org_id, attachment_id, contract_line_id, quantity) values (?, ?, ?, ?::numeric)", org, a, line, quantity);
        jdbc.update("update sub_attachment set status = 'VALIDATED', validated_by = ?, validated_at = now() where id = ?", gerant, a);
    }

    private void bill(String quantities, LocalDate end) {
        String made = JsonPath.read(ok(post(owner, "/api/markets/" + market + "/decomptes", "{\"periodEnd\":\"" + end + "\",\"lines\":[" + quantities + "]}")), "$.id");
        ok(post(owner, "/api/markets/decomptes/" + made + "/issue", "{\"version\":0,\"reason\":\"Quantités mesurées avec le client\"}"));
    }

    private static String q(UUID article, String quantity) { return "{\"key\":\"" + article + "\",\"quantity\":" + quantity + "}"; }

    /** A payment without invoice; keys: place, article (null = none), percent. */
    private void expense(String amount, LocalDate day, Object... keys) {
        UUID m = id("insert into cash_movement (org_id, movement_type, amount, movement_date, from_pot_id, project_id, money_kind, label, status, created_by) values (?, 'OUT', ?::numeric, ?, ?, ?, 'REAL', 'Essai', 'POSTED', ?) returning id",
                org, amount, day, bank, site, gerant);
        for (int i = 0; i < keys.length; i += 3) {
            jdbc.update("insert into cost_key (org_id, movement_id, project_id, place, lot, article_key, article_label, nature, percent) values (?, ?, ?, ?, ?, ?, ?, 'MATERIAUX', ?::numeric)", org, m, site, keys[i],
                    "LOT".equals(keys[i]) ? "Lot 1" : null, keys[i + 1] == null ? null : keys[i + 1].toString(), keys[i + 1] == null ? null : "Article", keys[i + 2]);
        }
    }

    private String page(String more) { return ok(get(owner, "/api/projects/" + site + "/margin" + more)); }

    private static BigDecimal n(String json, String path) { return new BigDecimal(JsonPath.read(json, path).toString()); }

    private static <T> T of(String json, UUID article, String field) { return JsonPath.<List<T>>read(json, "$.items[?(@.key == '" + article + "')]." + field).getFirst(); }

    private static BigDecimal sum(String json, String field) {
        return JsonPath.<List<Number>>read(json, "$.items[*]." + field).stream().map(v -> new BigDecimal(v.toString())).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** The « Done » of the step: 18 500 sold; ST 12 800; our 10,001 cut in three equal parts; 50 for the site; 7 nobody said for what. */
    @Test
    void theLines_addUpToTheMarginOfTheDashboard_toTheMillime() {
        LocalDate end = today.minusDays(3);
        done(line(contract, pipe, "ml", "12"), "1000", end);
        done(line(contract, trench, "m3", "8"), "100", end);
        expense("10.001", end, "LOT", pipe, "33.333333", "LOT", trench, "33.333333", "LOT", null, "33.333334");
        expense("50", end, "SITE", null, "100");
        expense("7", end);
        expense("400", end.plusDays(1), "LOT", valve, "100");
        bill(q(pipe, "900") + "," + q(trench, "100"), end);

        String all = page(""), board = ok(get(owner, "/api/cash/insight/dashboard/projects/" + site));
        BigDecimal margin = n(board, "$.account.margin.amount");
        assertThat(margin).isEqualByComparingTo("5632.999");
        assertThat(n(all, "$.margin.amount")).isEqualByComparingTo(margin);
        assertThat(sum(all, "left")).isEqualByComparingTo(margin);
        assertThat(n(all, "$.found.left")).isEqualByComparingTo(margin);
        assertThat(sum(all, "sold")).isEqualByComparingTo(n(board, "$.account.position.worksHt"));
        assertThat(sum(all, "sub").add(sum(all, "ours"))).isEqualByComparingTo(n(board, "$.account.margin.cost"));

        assertThat(JsonPath.<String>read(all, "$.items[0].key")).as("the price that loses comes first").isEqualTo(trench.toString());
        assertThat(PriceMarginTest.<String>of(all, trench, "state")).isEqualTo("LOSS");
        assertThat(n(all, "$.items[0].left")).isEqualByComparingTo("-303.333");
        assertThat(n(all, "$.lost")).isEqualByComparingTo("303.333");
        assertThat(PriceMarginTest.<String>of(all, pipe, "state")).isEqualTo("OK");
        assertThat(PriceMarginTest.<Integer>of(all, pipe, "percent")).isEqualTo(33);
        assertThat(PriceMarginTest.<String>of(all, valve, "state")).as("bought after the day counted").isEqualTo("NOTHING");
        assertThat(n(all, "$.margin.costAfter")).isEqualByComparingTo("400");
        assertThat(n(all, "$.apart")).isEqualByComparingTo("60.334");
        assertThat(n(all, "$.todo")).isEqualByComparingTo("7");

        String found = page("?status=LOSS&q=tranchee");
        assertThat(JsonPath.<Integer>read(found, "$.total")).isEqualTo(1);
        assertThat(n(found, "$.found.left")).isEqualByComparingTo("-303.333");
        assertThat(n(found, "$.margin.amount")).as("the filters change the lines, never the margin").isEqualByComparingTo(margin);
        assertThat(get(owner, "/api/projects/" + site + "/margin/export?status=LOSS").statusCode()).isEqualTo(200);
    }

    /** PX7 (T209): sold, and nothing written against it. It is not the best price of the chantier. */
    @Test
    void aPriceWithoutAnyCost_isNotAGain() {
        LocalDate end = today.minusDays(3);
        expense("300", end, "LOT", trench, "100");
        bill(q(pipe, "100") + "," + q(trench, "100"), end);
        String all = page("");
        assertThat(PriceMarginTest.<String>of(all, trench, "state")).isEqualTo("OK");
        assertThat(PriceMarginTest.<String>of(all, pipe, "state")).isEqualTo("NO_COST");
        assertThat(PriceMarginTest.<Object>of(all, pipe, "percent")).as("no 100 %").isNull();
        assertThat(JsonPath.<List<String>>read(all, "$.items[*].state")).as("after the prices that earn").containsSubsequence("OK", "NO_COST");
        assertThat(JsonPath.<Integer>read(all, "$.noCost")).isEqualTo(1);
        assertThat(n(all, "$.noCostSold")).isEqualByComparingTo(PriceMarginTest.<Number>of(all, pipe, "sold").toString());
        assertThat(sum(all, "left")).as("PX2 is not touched").isEqualByComparingTo(n(all, "$.margin.amount"));
        assertThat(JsonPath.<Integer>read(page("?status=NO_COST"), "$.total")).isEqualTo(1);
    }

    /** PX3: before the work, the prices alone. A TTC price is compared HT; another unit is not compared; the contract with its quantity gives the forecast. */
    @Test
    void beforeTheWork_aPriceBoughtDearerThanSold_isSaid() {
        UUID ttc = contract("ST-B", "CT-2", "TTC");
        line(contract, pipe, "ml", "21");
        line(ttc, pipe, "ml", "22.61");                  // 19 HT: under the client's price
        line(ttc, trench, "ml", "9");
        String all = page("");
        assertThat(JsonPath.<Object>read(all, "$.margin")).isNull();
        assertThat(PriceMarginTest.<String>of(all, pipe, "state")).isEqualTo("DEARER");
        assertThat(new BigDecimal(PriceMarginTest.<Number>of(all, pipe, "subPrice").toString())).isEqualByComparingTo("21");
        assertThat(PriceMarginTest.<Integer>of(all, pipe, "contracts")).isEqualTo(2);
        assertThat(n(all, "$.ahead")).as("1 000 m at 1 TND more").isEqualByComparingTo("1000");
        assertThat(PriceMarginTest.<Object>of(all, pipe, "sold")).isNull();
        assertThat(PriceMarginTest.<Boolean>of(all, trench, "otherUnit")).isTrue();
        assertThat(PriceMarginTest.<Object>of(all, trench, "subPrice")).isNull();
        assertThat(PriceMarginTest.<String>of(all, trench, "state")).isEqualTo("NOTHING");

        jdbc.update("update bordereau_line set provisional = true where article_id = ?", pipe);
        assertThat(PriceMarginTest.<String>of(page(""), pipe, "state")).as("the client has not signed this price: nothing to say").isEqualTo("NOTHING");
    }

    /** PX2: after a starting position, only what HYDRA billed, and the costs after that day. */
    @Test
    void aStartingPosition_isTakenOff() {
        LocalDate day = today.minusDays(40), end = today.minusDays(3);
        ok(put(owner, "/api/markets/" + market + "/opening", "{\"asOf\":\"" + day + "\",\"number\":2,\"received\":0,\"lines\":[" + q(pipe, "400") + "]}"));
        expense("700", day.minusDays(1), "LOT", pipe, "100");
        expense("300", end, "LOT", pipe, "100");
        assertThat(JsonPath.<Object>read(page(""), "$.margin")).as("nothing billed in HYDRA yet").isNull();
        bill(q(pipe, "100"), end);
        String all = page("");
        assertThat(n(all, "$.margin.amount")).isEqualByComparingTo("1700");
        assertThat(sum(all, "left")).isEqualByComparingTo("1700");
        assertThat(new BigDecimal(PriceMarginTest.<Number>of(all, pipe, "quantity").toString())).isEqualByComparingTo("100");
    }

    /** PX6. */
    @Test
    void whoMayNotReadBoth_isRefused() {
        String path = "/api/projects/" + site + "/margin";
        ok(get(member("CHEF_PROJET", site), path));
        refused(get(member("CHEF_CHANTIER", site), path), 403, "");
        refused(get(member("ACHAT", site), path), 403, "");
        refused(get(member("CHEF_PROJET", project("PRJ-B", gerant)), path), 404, "PROJECT_NOT_FOUND");
        refused(get(member("CHEF_PROJET", project("PRJ-C", gerant)), path + "/export"), 404, "PROJECT_NOT_FOUND");
        company("SOC-B");
        refused(get(signIn(user(null, true)), path), 404, "PROJECT_NOT_FOUND");
    }

    @Test
    void aChantierWithoutMarket_saysSo() {
        jdbc.update("update mkt_market set archived_at = now() where id = ?", market);
        String all = page("");
        assertThat(JsonPath.<Boolean>read(all, "$.market")).isFalse();
        assertThat(JsonPath.<Integer>read(all, "$.total")).isZero();
    }
}
