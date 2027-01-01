package tn.hydra.draft;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.Test;
import tn.hydra.support.TrenchCompany;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T380 (docs/modules/market/papiers-du-mois.md PM1 to PM8). The line of {@link TrenchCompany}, invented data only. */
class MonthPapersTest extends TrenchCompany {

    private static final String API = "/api/month-papers";

    private String page() { return page(gerant); }

    private String page(String who) { return ok(get(who, API + "?projectId=" + site + "&end=" + today)); }

    private String prepare(String who, UUID... ids) { return ok(post(who, API, "{\"projectId\":\"" + site + "\",\"end\":\"" + today + "\",\"ids\":[" + String.join(",", java.util.Arrays.stream(ids).map(i -> "\"" + i + "\"").toList()) + "]}")); }

    private static Map<String, Object> card(String page, UUID id) { return JsonPath.<List<Map<String, Object>>>read(page, "$.papers[?(@.id == '" + id + "')]").getFirst(); }

    private static BigDecimal amount(String page, UUID id) { return new BigDecimal(card(page, id).get("amount").toString()); }

    private static String words(String page, UUID id) { return card(page, id).get("missing").toString(); }

    private void prices() {
        client(hard, "FULL");
        ok(put(gerant, PRICES, say(site, contract, hard, null, "SUPPLEMENT")));
    }

    /** The two papers, to the millime, then nothing more to bill. */
    @Test
    void theTwoDrafts_toTheMillime_thenNothingTwice() {
        prices();
        dug(500, 600);
        answer(true);
        String page = page();
        assertThat(JsonPath.<List<String>>read(page, "$.papers[*].id")).as("the subcontractors, then the client").containsExactly(contract.toString(), market.toString());
        assertThat(amount(page, contract)).isEqualByComparingTo("966.825");       // 96,00 × 6,000 + 19,30 × 20,250
        assertThat(amount(page, market)).isEqualByComparingTo("1645.150");        // 76,70 × 10,000 + 19,30 × 45,500
        assertThat(card(page, market).get("state")).isEqualTo("READY");
        assertThat(jdbc.queryForObject("select count(*) from mkt_decompte where org_id = ?", Integer.class, org)).as("reading writes nothing").isZero();

        String made = prepare(gerant, contract, market);
        assertThat(JsonPath.<List<Object>>read(made, "$.refused")).isEmpty();
        assertThat(card(made, contract).get("state")).isEqualTo("DRAFT");
        assertThat(amount(made, contract)).isEqualByComparingTo("966.825");
        assertThat(amount(made, market)).isEqualByComparingTo("1645.150");
        assertThat(jdbc.queryForList("select status from sub_attachment where org_id = ? union all select status from mkt_decompte where org_id = ?", String.class, org, org)).as("nothing issued").containsExactly("DRAFT", "DRAFT");
        assertThat(jdbc.queryForObject("select count(*) from cash_movement where org_id = ? and movement_type = 'OUT'", Integer.class, org)).isZero();

        // pressed twice, or by two people: one draft
        assertThat(JsonPath.<List<String>>read(prepare(gerant, contract, market), "$.refused[*].why").toString()).contains("déjà en brouillon");
        UUID bill = jdbc.queryForObject("select id from mkt_decompte where market_id = ?", UUID.class, market), paper = jdbc.queryForObject("select id from sub_attachment where contract_id = ?", UUID.class, contract);
        ok(post(gerant, "/api/markets/decomptes/" + bill + "/issue", "{\"version\":0,\"reason\":\"Mesuré avec le client\"}"));
        ok(post(gerant, "/api/subcontracts/attachments/" + paper + "/validate?version=0", "{\"reason\":\"Mesuré avec lui\"}"));
        page = page();
        for (UUID id : List.of(contract, market)) {
            assertThat(card(page, id).get("state")).isEqualTo("NOTHING");
            assertThat(amount(page, id)).isEqualByComparingTo("0");
        }
        assertThat(JsonPath.<List<String>>read(prepare(gerant, market), "$.refused[*].why").toString()).contains("Rien de nouveau");
    }

    /** PM4: paid whole before the price of the rock was said, then put right once. */
    @Test
    void theRockPaidAsATrench_isTakenBack_once() {
        dug(500, 600);
        answer(true);
        prepare(gerant, market);
        UUID first = jdbc.queryForObject("select id from mkt_decompte where market_id = ?", UUID.class, market);
        ok(post(gerant, "/api/markets/decomptes/" + first + "/issue", "{\"version\":0,\"reason\":\"Mesuré avec le client\"}"));
        client(hard, "FULL");
        assertThat(amount(page(), market)).as("19,30 × (45,500 − 10,000)").isEqualByComparingTo("685.150");
        prepare(gerant, market);
        assertThat(jdbc.queryForObject("select quantity from mkt_decompte_line l join mkt_decompte d on d.id = l.decompte_id where d.market_id = ? and d.status = 'DRAFT' and l.article_key = ?", BigDecimal.class, market, dig.toString())).isEqualByComparingTo("-19.3");
        UUID second = jdbc.queryForObject("select id from mkt_decompte where market_id = ? and status = 'DRAFT'", UUID.class, market);
        ok(post(gerant, "/api/markets/decomptes/" + second + "/issue", "{\"version\":0,\"reason\":\"Mesuré avec le client\"}"));
        assertThat(card(page(), market).get("state")).isEqualTo("NOTHING");
    }

    /** PM6, PM7: what is missing is said; a draft is never changed from here. */
    @Test
    void whatIsMissing_isSaid_andADraftIsLeftAlone() {
        prices();
        dug(500, 560);
        UUID waits = id("insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, note, asked_article_id) values (gen_random_uuid(), ?, ?, 'WORK', 'mobile', ?, now(), 'Conduite A', ?) returning id", org, site, chiefId, dig);
        jdbc.update("insert into lin_seen (id, org_id, project_id, line_id, step, from_pk, to_pk, seen_on, created_by) values (?, ?, ?, ?, 'Tranchée', 560, 600, current_date, ?)", waits, org, site, line, chiefId);
        String page = page();
        assertThat(num(page, "$.toVerify")).isEqualByComparingTo("1");
        assertThat(words(page, market)).contains("20 m de rocher attendent la réponse du client");
        // 54,90 − 19,30 = 35,60 m³ for the client; 54,90 for the subcontractor
        assertThat(amount(page, market)).isEqualByComparingTo("356.000");
        assertThat(amount(page, contract)).isEqualByComparingTo("329.400");
        prepare(gerant, market, contract);
        ok(post(boss, "/api/places/stretches/" + waits + "/accept", "{\"team\":null,\"lines\":[{\"articleId\":\"" + dig + "\",\"measure\":\"TRENCH\",\"quantity\":null}]}"));
        page = page();
        assertThat(amount(page, market)).as("the draft does not move").isEqualByComparingTo("356.000");
        assertThat(words(page, market)).contains("41,1 m3 de plus que ce brouillon");
        assertThat(words(page, contract)).contains("41,1 m3 de plus que ce brouillon");
        id("insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, status, article_key, article_label, done_quantity, done_uom, decided_by, decided_at) values (gen_random_uuid(), ?, ?, 'WORK', 'mobile', ?, now(), 'ACCEPTED', ?, 'Fouille', 7, 'm3', ?, now()) returning id", org, site, chiefId, dig.toString(), gerantId);
        assertThat(words(page(), contract)).as("nobody said who dug").contains("7 m3 acceptés sans dire qui");
    }

    /** PM4: the site says less than what is billed: said, never taken back alone. */
    @Test
    void theMarksOfTheRock_areNotAWorkThatWaits() {
        UUID entry = id("insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, note) values (gen_random_uuid(), ?, ?, 'WORK', 'mobile', ?, now(), 'Le rocher commence ici') returning id", org, site, chiefId);
        jdbc.update("insert into lin_rock_mark (id, org_id, project_id, line_id, side, pk, marked_at, entry_id, created_by) values (gen_random_uuid(), ?, ?, ?, 'BEGIN', 540, now(), ?, ?)", org, site, line, entry, chiefId);
        assertThat(num(page(), "$.toVerify")).as("they have their own page, « Rocher » (T409)").isZero();
    }

    @Test
    void billedMoreThanTheSite_isSaid_notTakenBack() {
        dug(500, 600);
        String body = "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"key\":\"" + dig + "\",\"quantity\":100}]}";
        String bill = text(ok(post(gerant, "/api/markets/" + market + "/decomptes", body)), "$.id");
        ok(post(gerant, "/api/markets/decomptes/" + bill + "/issue", "{\"version\":0,\"reason\":\"Mesuré avec le client\"}"));
        assertThat(card(page(), market).get("state")).isEqualTo("NOTHING");
        assertThat(words(page(), market)).contains("100 m3 déjà au client", "96 m3 acceptés sur le chantier");
    }

    @Test
    void whoMay_andWhatIsRefused() {
        dug(500, 600);
        assertThat(get(member("CHEF_CHANTIER", site), API + "?projectId=" + site).statusCode()).isEqualTo(403);
        for (String none : List.of(member("CHEF_PROJET", otherSite), stranger())) {
            assertThat(get(none, API + "?projectId=" + site).statusCode()).isEqualTo(404);
            assertThat(post(none, API, "{\"projectId\":\"" + site + "\",\"end\":\"" + today + "\",\"ids\":[\"" + market + "\"]}").statusCode()).isEqualTo(404);
        }
        assertThat(get(gerant, API + "?projectId=" + site + "&end=" + today.plusDays(1)).statusCode()).as("a day to come").isEqualTo(400);
        assertThat(post(gerant, API, "{\"projectId\":\"" + otherSite + "\",\"end\":\"" + today + "\",\"ids\":[\"" + market + "\"]}").statusCode()).as("not a paper of this chantier").isEqualTo(404);
        String default_ = ok(get(gerant, API + "?projectId=" + site));
        assertThat(text(default_, "$.end")).isEqualTo((today.getDayOfMonth() <= 10 ? today.withDayOfMonth(1).minusDays(1) : today).toString());
    }
}
