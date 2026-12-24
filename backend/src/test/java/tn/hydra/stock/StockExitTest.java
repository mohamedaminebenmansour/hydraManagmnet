package tn.hydra.stock;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.ServerTest;

import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T117 (docs/modules/stock/sortie.md SX1 to SX8): an exit says for which article and who took it, a loss its cause and a photo. Fake data only. */
class StockExitTest extends ServerTest {

    private static final String API = "/api/stock/exits";
    private final LocalDate today = LocalDate.now(ZoneId.of("Africa/Tunis"));
    private UUID gerant, site, article, tube, store, central, st, contract;
    private String owner, keeper;

    @BeforeEach
    void data() {
        gerant = company("SOC-A");
        site = project("PRJ-A", gerant);
        article = id("insert into project_article (org_id, project_id) values (?, ?) returning id", org, site);
        UUID v = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'V1', 'ACTIVE') returning id", org, site);
        jdbc.update("""
                insert into bordereau_line (org_id, version_id, section_path, article_no, sort_order, designation, unit_raw, unit, quantity, unit_price, article_id)
                values (?, ?, array['Lot 1'], '101', 1, 'Pose PEHD', 'ML', 'ML', 400, 20, ?)
                """, org, v, article);
        tube = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'T1', 'Tube PEHD', 'ML', ?) returning id", org, gerant);
        store = id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt PRJ-A', ?) returning id", org, site, gerant);
        central = id("insert into stock_location (org_id, type, name, created_by) values (?, 'CENTRAL', 'Dépôt central', ?) returning id", org, gerant);
        st = id("insert into party (org_id, type, name) values (?, 'SUB', 'ST-1') returning id", org);
        contract = id("insert into sub_contract (org_id, reference, title, project_id, party_id, created_by) values (?, 'CT-1', 'Pose', ?, ?, ?) returning id", org, site, st, gerant);
        owner = signIn(gerant);
        keeper = member("MAGASIN", site);
        for (UUID place : List.of(store, central)) {
            ok(post(owner, "/api/stock/moves", "{\"moveType\":\"IN\",\"qty\":100,\"uom\":\"ML\",\"toLocationId\":\"" + place + "\",\"itemId\":\"" + tube + "\"}"));
        }
    }

    private static String q(Object v) { return v == null ? "null" : "\"" + v + "\""; }

    private String exit(UUID id, String kind, UUID place, UUID project, int quantity, UUID art, boolean whole, UUID party, String receiver, UUID cause) {
        return "{\"id\":\"" + id + "\",\"kind\":\"" + kind + "\",\"locationId\":\"" + place + "\",\"projectId\":" + q(project) + ",\"day\":\"" + today + "\",\"lines\":[{\"itemId\":\"" + tube
                + "\",\"quantity\":" + quantity + "}],\"articleId\":" + q(art) + ",\"wholeSite\":" + whole + ",\"partyId\":" + q(party) + ",\"receiver\":" + q(receiver) + ",\"causeId\":" + q(cause) + "}";
    }

    private String work(int quantity) { return exit(UUID.randomUUID(), "WORK", store, null, quantity, article, false, null, "Ali", null); }

    private String loss(int quantity, UUID art, UUID cause) { return exit(UUID.randomUUID(), "LOSS", store, null, quantity, art, false, null, null, cause); }

    private HttpResponse<String> send(String session, String json, int photos) { return form(session, API, "exit", json, "files", "image/png", photos); }

    private String start() { return ok(get(keeper, API + "/start?locationId=" + store)); }

    private UUID cause(String label) { return UUID.fromString(JsonPath.<List<String>>read(start(), "$.causes[?(@.label == '" + label + "')].id").getFirst()); }

    private BigDecimal left() { return JsonPath.<List<Object>>read(start(), "$.items[*].inStock").stream().map(x -> new BigDecimal(x.toString())).findFirst().orElse(BigDecimal.ZERO); }

    private String first(String path) { return JsonPath.read(ok(get(keeper, API)), "$.items[0]." + path); }

    private String articlePage() { return ok(get(owner, "/api/projects/" + site + "/articles/" + article)); }

    @Test
    void anExitForTheWork_saysTheArticleAndWho_andTheArticleShowsIt() {
        ok(send(keeper, work(30), 0));
        assertThat(left()).isEqualByComparingTo("70");
        assertThat(first("receiver")).isEqualTo("Ali");
        assertThat(first("article")).isEqualTo("101 — Pose PEHD");
        assertThat(JsonPath.<Integer>read(ok(get(keeper, API)), "$.losses")).isZero();
        assertThat(JsonPath.<List<String>>read(start(), "$.receivers")).containsExactly("Ali");
        assertThat(JsonPath.<Number>read(articlePage(), "$.exits[0].used").doubleValue()).isEqualTo(30);
        assertThat(get(owner, API + "/export").statusCode()).isEqualTo(200);

        refused(send(keeper, exit(UUID.randomUUID(), "WORK", store, null, 5, null, false, null, "Ali", null), 0), 400, "EXIT_ARTICLE_REQUIRED");
        refused(send(keeper, exit(UUID.randomUUID(), "WORK", store, null, 5, article, false, null, null, null), 0), 400, "EXIT_RECEIVER");
        refused(send(keeper, exit(UUID.randomUUID(), "WORK", store, null, 5, UUID.randomUUID(), false, null, "Ali", null), 0), 400, "EXIT_ARTICLE");
        ok(send(keeper, exit(UUID.randomUUID(), "WORK", store, null, 5, null, true, null, "Ali", null), 0));
        assertThat(left()).isEqualByComparingTo("65");
    }

    @Test
    void aLoss_needsACauseAndAPhoto() {
        UUID theft = cause("Vol");
        refused(send(keeper, loss(4, null, null), 1), 400, "EXIT_CAUSE_REQUIRED");
        assertThat(send(keeper, loss(4, null, theft), 0).body()).contains("EXIT_PHOTO_REQUIRED");
        assertThat(left()).as("nothing was written").isEqualByComparingTo("100");
        ok(send(keeper, loss(4, article, theft), 1));
        assertThat(first("cause")).isEqualTo("Vol");
        assertThat(JsonPath.<Integer>read(ok(get(keeper, API + "?kind=LOSS")), "$.losses")).isEqualTo(1);
        assertThat(get(keeper, API + "/photos/" + first("photos[0]")).statusCode()).isEqualTo(200);
        assertThat(JsonPath.<Number>read(articlePage(), "$.exits[0].lost").doubleValue()).isEqualTo(4);
    }

    @Test
    void theSameExitSentTwice_isOne_andTheStoreNeverGoesUnderZero() {
        String one = work(60);
        ok(send(keeper, one, 0));
        ok(send(keeper, one, 0));
        assertThat(left()).isEqualByComparingTo("40");
        assertThat(send(keeper, work(41), 0).statusCode()).isBetween(400, 422);
        assertThat(left()).isEqualByComparingTo("40");
        assertThat(jdbc.queryForObject("select count(*) from stock_exit where org_id = ?", Integer.class, org)).isEqualTo(1);
    }

    @Test
    void anExitIsTakenBackOnce_andLeavesTheArticle() {
        ok(send(keeper, work(10), 0));
        String reverse = "/api/stock/moves/" + first("moveId") + "/reverse";
        ok(post(keeper, reverse, "{\"reason\":\"Erreur\"}"));
        assertThat(post(keeper, reverse, "{\"reason\":\"Encore\"}").body()).contains("MOVE_REVERSED");
        assertThat(left()).isEqualByComparingTo("100");
        assertThat(JsonPath.<Boolean>read(ok(get(keeper, API)), "$.items[0].cancelled")).isTrue();
        assertThat(JsonPath.<List<Object>>read(articlePage(), "$.exits")).isEmpty();
    }

    @Test
    void whatASubcontractorTook_waitsOnHisAccount_untilItIsTakenBack() {
        ok(send(keeper, exit(UUID.randomUUID(), "WORK", store, null, 10, article, false, st, null, null), 0));
        String candidates = "/api/subcontracts/" + contract + "/candidates", move = first("moveId");
        assertThat(first("receiver")).isEqualTo("ST-1");
        assertThat(ok(get(owner, candidates))).contains(move);
        ok(post(keeper, "/api/stock/moves/" + move + "/reverse", "{\"reason\":\"Erreur\"}"));
        assertThat(ok(get(owner, candidates))).doesNotContain(move);
        UUID other = id("insert into party (org_id, type, name) values (?, 'SUB', 'ST-2') returning id", org);
        refused(send(keeper, exit(UUID.randomUUID(), "WORK", store, null, 1, article, false, other, null, null), 0), 400, "EXIT_TEAM");
    }

    @Test
    void theCentralStore_asksForWhichChantier_oneThePersonSees() {
        refused(send(keeper, exit(UUID.randomUUID(), "WORK", central, null, 5, null, true, null, "Ali", null), 0), 400, "EXIT_PROJECT_REQUIRED");
        UUID hidden = project("PRJ-B", gerant);
        assertThat(send(member("CHEF_CHANTIER", site), exit(UUID.randomUUID(), "WORK", central, hidden, 5, null, true, null, "Ali", null), 0).statusCode()).isIn(403, 404);
        ok(send(keeper, exit(UUID.randomUUID(), "WORK", central, site, 5, article, false, null, "Ali", null), 0));
        assertThat(first("projectName")).isEqualTo("PRJ-A");
    }

    @Test
    void whoMayNotMoveTheStock_andAnotherCompany_getNothing() {
        ok(send(keeper, loss(4, null, cause("Vol")), 1));
        String photo = first("photos[0]");
        assertThat(send(member("COMPTABLE", site), work(1), 0).statusCode()).isEqualTo(403);
        String stolen = work(1), stranger = signIn(company("SOC-B"));
        assertThat(JsonPath.<Integer>read(ok(get(stranger, API)), "$.total")).isZero();
        assertThat(get(stranger, API + "/photos/" + photo).statusCode()).isEqualTo(404);
        assertThat(get(stranger, API + "/start?locationId=" + store).statusCode()).isEqualTo(404);
        assertThat(send(stranger, stolen, 0).statusCode()).isIn(403, 404);
    }
}
