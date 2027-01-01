package tn.hydra.place;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * T401 (docs/modules/line/prix-du-rocher.md RP1 to RP6): the price of the rock, one for the client and one for the subcontractor. The line of the worked example: 100 m of trench, 96,00 m³, of which 20 m
 * and 19,30 m³ in rock. Client: trench 10,000, rock 45,500. Subcontractor: trench 6,000, supplement for rock 20,250. Invented data only.
 */
class RockPriceTest extends WebCompany {

    private static final String PRICES = "/api/rock-prices";
    private final UUID line = UUID.randomUUID(), rock = UUID.randomUUID();
    private String boss, other;
    private UUID chiefId, version, dig, hard, hardMetre, lump, market, contract, hisDig, hisRock;

    @BeforeEach
    void contracts() {
        boss = member("CONDUCTEUR", site);
        other = member("CHEF_PROJET", site);
        member("CHEF_CHANTIER", site);
        chiefId = jdbc.queryForObject("select u.id from app_user u join project_member m on m.user_id = u.id join user_role r on r.user_id = u.id join role x on x.id = r.role_id where x.code = 'CHEF_CHANTIER' and m.project_id = ?", UUID.class, site);
        version = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'Initial', 'ACTIVE') returning id", org, site);
        dig = article("3.1", "Fouille en tranchée", "m3", 900, "10");
        hard = article("3.2", "Fouille en rocher", "m3", 200, "45.5");
        hardMetre = article("3.3", "Plus-value rocher au mètre", "ml", 200, "30");
        lump = article("9.1", "Installation", "ff", 1, "1000");
        market = id("insert into mkt_market (org_id, project_id, party_id, reference, signed_on, created_by) values (?, ?, ?, 'M-1', current_date - 60, ?) returning id", org, site, party("OTHER", "MO-1"), gerantId);
        contract = id("insert into sub_contract (org_id, reference, title, project_id, party_id, created_by) values (?, 'CT-1', 'Tranchée', ?, ?, ?) returning id", org, site, party("SUB", "ST-A"), gerantId);
        hisDig = his(1, "Fouille", dig, "6");
        hisRock = his(2, "Supplément rocher", hard, "20.25");
        ok(put(boss, "/api/places/lines", "{\"id\":\"" + line + "\",\"projectId\":\"" + site + "\",\"name\":\"Conduite A\",\"text\":\"Point;PK;Profondeur;Diamètre\\nP1;500;1,30;160\\nP2;560;1,55;160\\nP3;600;1,675;160\",\"version\":null}"));
        ok(post(boss, "/api/places/rocks/measures", "{\"id\":\"" + rock + "\",\"lineId\":\"" + line + "\",\"from\":540,\"to\":560}"));
    }

    private UUID article(String no, String name, String unit, int quantity, String price) {
        return id("insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price) values (?, ?, ?, ?, ?, ?, ?, ?::numeric) returning article_id", org, version, no, quantity, name, unit, quantity, price);
    }

    private UUID his(int position, String name, UUID article, String price) {
        return id("insert into sub_contract_line (org_id, contract_id, position, designation, unit, quantity, unit_price, article_id, created_by) values (?, ?, ?, ?, 'm3', 900, ?::numeric, ?, ?) returning id", org, contract, position, name, price, article, gerantId);
    }

    /** The foreman says it, the office accepts it: dug by the subcontractor. */
    private void dug(int from, int to) {
        UUID e = id("insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, note, asked_article_id) values (gen_random_uuid(), ?, ?, 'WORK', 'mobile', ?, now(), 'Conduite A', ?) returning id", org, site, chiefId, dig);
        jdbc.update("insert into lin_seen (id, org_id, project_id, line_id, step, from_pk, to_pk, seen_on, created_by) values (?, ?, ?, ?, 'Tranchée', ?, ?, current_date, ?)", e, org, site, line, from, to, chiefId);
        ok(post(boss, "/api/places/stretches/" + e + "/accept", "{\"team\":\"" + contract + "\",\"lines\":[{\"articleId\":\"" + dig + "\",\"measure\":\"TRENCH\",\"quantity\":null}]}"));
    }

    private static String say(UUID project, UUID book, UUID article, UUID dig, String way) {
        return "{\"projectId\":\"" + project + "\",\"book\":\"" + book + "\",\"articleId\":" + (article == null ? "null" : "\"" + article + "\"") + ",\"digArticleId\":" + (dig == null ? "null" : "\"" + dig + "\"") + ",\"way\":" + (way == null ? "null" : "\"" + way + "\"") + "}";
    }

    private void client(UUID article, String way) { ok(put(gerant, PRICES, say(site, market, article, dig, way))); }

    private String answerBody(boolean yes, String self) {
        return "{\"projectId\":\"" + site + "\",\"ids\":[\"" + rock + "\"],\"accepted\":" + yes + ",\"agent\":\"Agent du client\",\"reason\":" + (yes ? "null" : "\"Terrain dur\"") + ",\"self\":" + (self == null ? "null" : "\"" + self + "\"") + "}";
    }

    private HttpResponse<String> send(String session, boolean yes, String self) { return form(session, "/api/places/rocks/answers", "answer", answerBody(yes, self), "paper", "image/png", 0); }

    private void answer(boolean yes) { ok(send(other, yes, null)); }

    /** The quantity of the site, cumul, proposed by the next bill. */
    private BigDecimal bill(UUID article, String field) { return figure(ok(post(gerant, "/api/markets/" + market + "/decomptes/preview?end=" + today, "[]")), "key", article, field); }

    private BigDecimal paper(UUID hisLine, String field) { return figure(ok(post(gerant, "/api/subcontracts/" + contract + "/attachments/preview?end=" + today, "[]")), "contractLineId", hisLine, field); }

    private static BigDecimal figure(String json, String key, UUID id, String field) {
        Object v = JsonPath.<List<Object>>read(json, "$.lines[?(@." + key + " == '" + id + "')]." + field).getFirst();
        return v == null ? null : new BigDecimal(v.toString());
    }

    private String notes(String path) { return JsonPath.<List<String>>read(ok(post(gerant, path + "/preview?end=" + today, "[]")), "$.rock").toString(); }

    private String clientNotes() { return notes("/api/markets/" + market + "/decomptes"); }

    private String hisNotes() { return notes("/api/subcontracts/" + contract + "/attachments"); }

    @Test
    void nothingSaid_nothingCalculated_andItIsSaid() {
        dug(500, 600);
        answer(true);
        assertThat(bill(dig, "onSite")).isEqualByComparingTo("96.00");
        assertThat(bill(hard, "onSite")).isNull();
        assertThat(clientNotes()).contains("Pas de prix du rocher").contains("20 m");
        assertThat(hisNotes()).contains("Pas de prix du rocher");
    }

    /** RP1, RP2, RP3: a full price takes the place of the ordinary trench for the client, a supplement is added for the subcontractor. The two never meet. */
    @Test
    void twoPrices_neverMeet_andNothingIsPaidTwice() {
        dug(500, 560);
        dug(560, 600);
        client(hard, "FULL");
        ok(put(gerant, PRICES, say(site, contract, hard, null, "SUPPLEMENT")));
        assertThat(bill(dig, "onSite")).as("the rock waits for the client: in no article").isEqualByComparingTo("76.70");
        assertThat(bill(hard, "onSite")).isEqualByComparingTo("0");
        assertThat(clientNotes()).contains("20 m de rocher attendent la réponse du client");
        assertThat(paper(hisDig, "onSite")).as("his trench is paid whole").isEqualByComparingTo("96.00");
        assertThat(paper(hisRock, "onSite")).isEqualByComparingTo("0");

        answer(true);
        assertThat(bill(dig, "onSite")).isEqualByComparingTo("76.70");
        assertThat(bill(hard, "onSite")).isEqualByComparingTo("19.30");
        assertThat(paper(hisDig, "onSite")).isEqualByComparingTo("96.00");
        assertThat(paper(hisRock, "onSite")).isEqualByComparingTo("19.30");

        // by hand: 76,70 × 10,000 = 767,000 and 19,30 × 45,500 = 878,150; 96,00 × 6,000 = 576,000 and 19,30 × 20,250 = 390,825
        String typed = ok(post(gerant, "/api/markets/" + market + "/decomptes/preview?end=" + today, "[{\"key\":\"" + dig + "\",\"quantity\":76.7},{\"key\":\"" + hard + "\",\"quantity\":19.3}]"));
        assertThat(num(typed, "$.figures.worksHt")).isEqualByComparingTo("1645.150");
        String his = ok(post(gerant, "/api/subcontracts/" + contract + "/attachments/preview?end=" + today, "[{\"contractLineId\":\"" + hisDig + "\",\"quantity\":96},{\"contractLineId\":\"" + hisRock + "\",\"quantity\":19.3}]"));
        assertThat(num(his, "$.periodAmount")).isEqualByComparingTo("966.825");
    }

    @Test
    void byTheMetre_andRefused() {
        dug(500, 600);
        client(hardMetre, "FULL");
        ok(put(gerant, PRICES, say(site, contract, hard, dig, "FULL")));
        answer(false);
        assertThat(bill(dig, "onSite")).as("refused: an ordinary trench").isEqualByComparingTo("96.00");
        assertThat(bill(hardMetre, "onSite")).isEqualByComparingTo("0");
        assertThat(clientNotes()).contains("comptés en fouille ordinaire").doesNotContain("sous-traitant");
        assertThat(hisNotes()).as("RP6").contains("Vous les devez peut-être à ce sous-traitant");
        assertThat(paper(hisRock, "onSite")).isEqualByComparingTo("0");
        answer(true);
        assertThat(bill(hardMetre, "onSite")).as("metres, as the article").isEqualByComparingTo("20");
        assertThat(bill(dig, "onSite")).isEqualByComparingTo("76.70");
        // the other way: a supplement leaves the trench whole
        client(hardMetre, "SUPPLEMENT");
        assertThat(bill(dig, "onSite")).isEqualByComparingTo("96.00");
        assertThat(bill(hardMetre, "onSite")).isEqualByComparingTo("20");
    }

    /** RP3: no depth, no m³, and the page says what is missing. */
    @Test
    void withoutADepth_noVolumeIsInvented() {
        dug(500, 600);
        answer(true);
        client(hard, "FULL");
        jdbc.update("update lin_point set depth = null where line_id = ? and label = 'P2'", line);
        assertThat(bill(hard, "onSite")).isNull();
        assertThat(bill(dig, "onSite")).as("no figure, never the metres paid twice").isNull();
        assertThat(clientNotes()).contains("Pas de m³ pour le rocher").contains("la profondeur entre P1 et P2");
    }

    /** RP5: once on an issued paper, the answer and the price stay; the next bill counts nothing again. */
    @Test
    void onAnIssuedBill_nothingMoves_untilItIsTakenBack() {
        dug(500, 600);
        answer(true);
        client(hard, "FULL");
        String body = "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"key\":\"" + dig + "\",\"quantity\":76.7},{\"key\":\"" + hard + "\",\"quantity\":19.3}]}";
        String bill = text(ok(post(gerant, "/api/markets/" + market + "/decomptes", body)), "$.id");
        ok(send(other, true, null));                   // a draft freezes nothing
        ok(post(gerant, "/api/markets/decomptes/" + bill + "/issue", "{\"version\":0,\"reason\":\"Mesuré avec le client\"}"));
        assertThat(bill(hard, "before")).isEqualByComparingTo("19.30");
        assertThat(bill(hard, "onSite")).as("nothing more to bill").isEqualByComparingTo("19.30");
        var refused = send(other, false, null);
        assertThat(refused.statusCode()).isEqualTo(409);
        assertThat(refused.body()).contains("ROCK_ON_PAPER", "décompte n°1");
        assertThat(put(gerant, PRICES, say(site, market, hard, null, "SUPPLEMENT")).body()).contains("ROCK_PRICE_USED");
        assertThat(JsonPath.<List<Boolean>>read(ok(get(gerant, PRICES + "?projectId=" + site)), "$.books[*].used")).containsExactly(true, false);
        ok(post(gerant, "/api/markets/decomptes/" + bill + "/take-back", "{\"version\":1,\"reason\":\"Erreur de date\"}"));
        answer(false);
        assertThat(bill(hard, "onSite")).isEqualByComparingTo("0");
    }

    /** RP5 for the subcontractor. */
    @Test
    void onAValidatedAttachement_theAnswerStays() {
        dug(500, 600);
        answer(true);
        ok(put(gerant, PRICES, say(site, contract, hard, null, "SUPPLEMENT")));
        String paper = text(ok(post(gerant, "/api/subcontracts/" + contract + "/attachments", "{\"periodEnd\":\"" + today + "\",\"lines\":[{\"contractLineId\":\"" + hisDig + "\",\"quantity\":96},{\"contractLineId\":\"" + hisRock + "\",\"quantity\":19.3}]}")), "$.id");
        ok(post(gerant, "/api/subcontracts/attachments/" + paper + "/validate?version=0", "{\"reason\":\"Mesuré avec lui\"}"));
        assertThat(send(other, false, null).body()).contains("ROCK_ON_PAPER", "attachement n°1");
        assertThat(paper(hisRock, "before")).isEqualByComparingTo("19.30");
        assertThat(paper(hisRock, "onSite")).isEqualByComparingTo("19.30");
    }

    /** RP4: who measured does not write the answer of the client; a small company says why, and it stays. */
    @Test
    void measuredAndAnswered_byTwoPeople() {
        var alone = send(boss, true, null);
        assertThat(alone.statusCode()).isEqualTo(409);
        assertThat(alone.body()).contains("une autre personne");
        ok(put(gerant, "/api/controls/ROCK_SELF", "{\"mode\":\"REASON\",\"fromAmount\":0}"));
        assertThat(send(boss, true, null).statusCode()).as("why?").isEqualTo(409);
        ok(send(boss, true, "Je suis seul au bureau"));
        assertThat(jdbc.queryForObject("select reason from control_pass where org_id = ? and code = 'ROCK_SELF'", String.class, org)).isEqualTo("Je suis seul au bureau");
    }

    @Test
    void whoMay_andWhatIsRefused() {
        String chef = member("CHEF_CHANTIER", site), far = member("CHEF_PROJET", otherSite), stranger = stranger();
        assertThat(get(chef, PRICES + "?projectId=" + site).statusCode()).isEqualTo(403);
        assertThat(get(far, PRICES + "?projectId=" + site).statusCode()).isEqualTo(404);
        assertThat(get(stranger, PRICES + "?projectId=" + site).statusCode()).isEqualTo(404);
        assertThat(put(stranger, PRICES, say(site, market, hard, dig, "FULL")).statusCode()).isEqualTo(404);
        String page = ok(get(gerant, PRICES + "?projectId=" + site));
        assertThat(num(page, "$.measured")).isEqualByComparingTo("20");
        assertThat(page).doesNotContain("45.5", "20.25");
        assertThat(JsonPath.<List<Object>>read(page, "$.books[*].said")).containsOnlyNulls();
        for (String bad : List.of(say(site, market, hard, null, "FULL"), say(site, market, hard, hard, "FULL"), say(site, market, lump, dig, "FULL"), say(site, market, hard, dig, "BOTH"), say(site, contract, hardMetre, dig, "FULL")))
            assertThat(put(gerant, PRICES, bad).statusCode()).as(bad).isEqualTo(400);
        assertThat(put(gerant, PRICES, say(otherSite, market, hard, dig, "FULL")).statusCode()).isEqualTo(404);
        client(hard, "FULL");
        assertThat(JsonPath.<List<String>>read(ok(get(gerant, PRICES + "?projectId=" + site)), "$.books[*].said.article.unit")).containsExactly("M3");
        ok(put(gerant, PRICES, say(site, market, null, null, null)));
        assertThat(JsonPath.<List<Object>>read(ok(get(gerant, PRICES + "?projectId=" + site)), "$.books[*].said")).containsOnlyNulls();
    }
}
