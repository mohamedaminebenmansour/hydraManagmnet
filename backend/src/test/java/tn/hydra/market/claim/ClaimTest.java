package tn.hydra.market.claim;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.market.MarketAccess;
import tn.hydra.support.ServerTest;

import java.math.BigDecimal;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** R-54-12 (docs/modules/market/argent-a-reclamer.md): what HYDRA finds, what a person asks, what the client answers. Through the real server, fake data only. */
class ClaimTest extends ServerTest {

    private static final String API = "/api/claims";
    private final LocalDate today = LocalDate.now(MarketAccess.TUNIS);
    private UUID site, client, gerant;
    private String owner, market, marketId;

    @BeforeEach
    void market() {
        gerant = company("SOC-A");
        site = project("PRJ-A", gerant);
        client = id("insert into party (org_id, type, name) values (?, 'OTHER', 'MO-A') returning id", org);
        UUID v = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'Initial', 'ACTIVE') returning id", org, site);
        jdbc.update("insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price) values (?, ?, '1', 1, 'Pose PEHD DN110', 'ML', 1000, 100)", org, v);
        owner = signIn(gerant);
        marketId = at(post(owner, "/api/markets", "{\"projectId\":\"" + site + "\",\"partyId\":\"" + client + "\",\"reference\":\"M-1\",\"vatRate\":0,\"retentionRate\":0,"
                + "\"retentionBase\":\"TTC\",\"rsRate\":0,\"vatWithholdingRate\":0,\"advanceAmount\":0,\"advanceRecoveryRate\":0}"), "$.id");
        market = "/api/markets/" + marketId;
    }

    /** AR2, AR3, AR6: found from the contract card, asked by a stamped letter, answered; the home page follows. */
    @Test
    void theContractCardSaysWhatCanBeAsked() {
        assertThat(home()).isEmpty();
        ok(card(today.minusDays(300), "10", 0));
        ok(form(owner, market + "/orders", "order", "{\"kind\":\"START\",\"paper\":\"OS\",\"datedOn\":\"" + today.minusDays(150) + "\",\"receivedOn\":\"" + today.minusDays(150) + "\",\"effectiveOn\":\""
                + today.minusDays(150) + "\"}", "file", "image/png", 0));
        String all = ok(get(owner, API));
        assertThat(JsonPath.<List<String>>read(all, "$.rows.items[*].kind")).containsExactly("ADVANCE", "PRICE_UPDATE");
        assertThat(new BigDecimal(JsonPath.read(all, "$.rows.items[0].amount").toString())).isEqualByComparingTo("10000");       // 10 % of 100 000
        assertThat(JsonPath.<String>read(all, "$.rows.items[1].reason")).startsWith("150 jours");
        assertThat(home()).containsExactly(2);

        String id = UUID.randomUUID().toString();
        ok(claim(owner, id, "ADVANCE", "9000", null, null));
        ok(claim(owner, id, "ADVANCE", "9000", null, null));
        refused(claim(owner, UUID.randomUUID().toString(), "ADVANCE", "9000", null, null), 409, "CLAIM_EXISTS");
        String d = ok(post(owner, "/api/letters/prepare", "{\"code\":\"ADVANCE\",\"claimId\":\"" + id + "\"}"));
        assertThat(JsonPath.<String>read(d, "$.body").replace('\u00a0', ' ')).contains("soit 9 000,000 TND");
        String letter = UUID.randomUUID().toString();
        ok(form(owner, "/api/letters", "letter", "{\"id\":\"" + letter + "\",\"projectId\":\"" + site + "\",\"direction\":\"OUT\",\"datedOn\":\"" + today.minusDays(2) + "\",\"partyName\":\"MO-A\","
                + "\"subject\":\"Avance\",\"body\":\"Bonjour\",\"channel\":\"HAND\",\"claimId\":\"" + id + "\",\"version\":0}", "files", "image/png", 0));
        assertThat(JsonPath.<String>read(ok(get(owner, "/api/letters/" + letter)), "$.link")).isEqualTo("Avance");
        String number = at(post(owner, "/api/letters/" + letter + "/issue?version=0", ""), "$.number");
        ok(form(owner, "/api/letters/" + letter + "/stamp", "stamp", "{\"on\":\"" + today.minusDays(1) + "\",\"version\":1}", "file", "image/png", 1));
        String c = ok(get(owner, API + "/" + id));
        assertThat(JsonPath.<String>read(c, "$.state")).isEqualTo("WAITING");
        assertThat(JsonPath.<String>read(c, "$.askRef")).isEqualTo(number);
        assertThat(home()).containsExactly(1);
        assertThat(JsonPath.<String>read(c, "$.reason")).startsWith("Le marché prévoit une avance de 10 %");

        refused(post(owner, API + "/" + id + "/answer", "{\"on\":\"" + today.minusDays(3) + "\",\"amount\":8000,\"version\":1}"), 400, "CLAIM_ANSWER_BEFORE");
        c = ok(post(owner, API + "/" + id + "/answer", "{\"on\":\"" + today + "\",\"amount\":8000,\"version\":1}"));
        assertThat(JsonPath.<String>read(c, "$.state")).isEqualTo("ACCEPTED");
        refused(post(owner, API + "/" + id + "/answer", "{\"on\":\"" + today + "\",\"version\":2}"), 409, "CLAIM_STATE");
        assertThat(JsonPath.<String>read(ok(post(owner, API + "/" + id + "/undo?version=2", "")), "$.state")).isEqualTo("WAITING");
        assertThat(JsonPath.<String>read(ok(post(owner, API + "/" + id + "/answer", "{\"on\":\"" + today + "\",\"note\":\"Pas prévu\",\"version\":3}")), "$.state")).isEqualTo("REFUSED");
        assertThat(JsonPath.<List<String>>read(ok(get(owner, API)), "$.rows.items[?(@.state == 'FOUND')].kind")).containsExactly("PRICE_UPDATE");
        assertThat(get(owner, "/api/history/MARKET?id=" + marketId).body()).contains("Pas prévu");
    }

    /** AR4, AR5: 100 000 to pay 45 days after the acceptance, paid in two parts; what was asked is not proposed twice. */
    @Test
    void interest() {
        String bill = bill(1000);
        ok(step(bill, "FILED", today.minusDays(100)));
        assertThat(kinds()).isEmpty();
        ok(step(bill, "ACCEPTED", today.minusDays(95)));                                                        // to pay before today − 50
        receive("50000", today.minusDays(40));
        String row = ok(get(owner, API));
        assertThat(JsonPath.<String>read(row, "$.rows.items[0].missing")).startsWith("Taux d'intérêt à saisir");
        assertThat(home()).isEmpty();
        ok(post(owner, API + "/rates", "{\"startsOn\":\"" + today.minusDays(400) + "\",\"rate\":7.3}"));
        refused(post(owner, API + "/rates", "{\"startsOn\":\"" + today.minusDays(400) + "\",\"rate\":8}"), 409, "RATE_EXISTS");
        assertThat(found()).isEqualByComparingTo("600");                                                        // 50 000 × 10 d + 50 000 × 50 d, 7.3 % on 365
        assertThat(home()).containsExactly(1);

        String id = UUID.randomUUID().toString(), c = ok(claim(owner, id, "LATE_INTEREST", "550", null, null));
        assertThat(JsonPath.<String>read(c, "$.detail").replace('\u00a0', ' ')).contains("Décompte n° 1", "50 jours de retard, 600,000 TND", "7,3 % à partir du");
        assertThat(JsonPath.<String>read(ok(post(owner, "/api/letters/prepare", "{\"code\":\"LATE_INTEREST\",\"claimId\":\"" + id + "\"}")), "$.body")).contains("Décompte n° 1").doesNotContain("[à compléter");
        assertThat(kinds()).containsExactly("LATE_INTEREST");                                                   // 50 left: under the minimum
        String rules = "{\"updateDays\":120,\"yearDays\":%d,\"minAmount\":%s,\"answerDays\":30,\"version\":%d}";
        refused(put(owner, API + "/settings", rules.formatted(364, "0", 0)), 400, "CLAIM_YEAR");
        ok(put(owner, API + "/settings", rules.formatted(365, "0", 0)));
        refused(put(owner, API + "/settings", rules.formatted(365, "0", 0)), 409, "CLAIM_SETTINGS_CHANGED");
        assertThat(found()).isEqualByComparingTo("50");
        assertThat(get(owner, API + "/export").statusCode()).isEqualTo(200);
        ok(step(bill, "RETURNED", today.minusDays(1)));                                                         // the client sent it back: nothing is due
        assertThat(kinds()).containsExactly("LATE_INTEREST");
        String rate = JsonPath.read(ok(get(owner, API + "/options")), "$.rates[0].id");
        ok(delete(owner, API + "/rates/" + rate));
        assertThat(get(owner, "/api/history/COMPANY").statusCode()).isEqualTo(200);
    }

    /** An indemnity for a stop caused by the client; the company may choose not to ask, and change its mind. */
    @Test
    void theStopsOfTheClient() {
        String stop = stop("Ordre du client");
        stop("Pluie");
        assertThat(kinds()).containsExactly("INDEMNITY");
        assertThat(home()).containsExactly(1);
        String id = UUID.randomUUID().toString();
        refused(claim(owner, id, "INDEMNITY", null, stop, null), 400, "CLAIM_AMOUNT");
        refused(claim(owner, id, "ADVANCE", "5", stop, null), 400, "CLAIM_STOP");
        ok(claim(owner, id, "INDEMNITY", null, stop, "Bonne relation avec le client"));
        assertThat(home()).isEmpty();
        assertThat(JsonPath.<String>read(ok(get(owner, API)), "$.rows.items[0].state")).isEqualTo("DROPPED");
        refused(post(owner, "/api/letters/prepare", "{\"code\":\"INDEMNITY\",\"claimId\":\"" + id + "\"}"), 409, "CLAIM_STATE");
        ok(post(owner, API + "/" + id + "/cancel", "{\"reason\":\"On demande\",\"version\":0}"));
        assertThat(JsonPath.<List<String>>read(ok(get(owner, API)), "$.rows.items[*].state")).containsExactly("FOUND");
        String again = UUID.randomUUID().toString();
        ok(claim(owner, again, "INDEMNITY", "4000", stop, null));
        ok(put(owner, API + "/" + again, "{\"amount\":4200.5,\"note\":\"Pelle et équipe\",\"version\":0}"));
        ok(post(owner, API + "/" + again + "/asked", "{\"on\":\"" + today.minusDays(31) + "\",\"ref\":\"12\",\"version\":1}"));
        assertThat(JsonPath.<Boolean>read(ok(get(owner, API + "/" + again)), "$.late")).isTrue();
        assertThat(JsonPath.<Integer>read(ok(get(owner, API + "?state=LATE&q=ordre")), "$.rows.total")).isEqualTo(1);
    }

    /** AR9, LR8: finance writes the letter of its claim, the office files the stamped copy; cancelled, the claim is to ask again. */
    @Test
    void financeWritesItsLetter_andACancelledLetterAsksNothing() {
        String finance = signIn(user("FINANCE", false)), id = UUID.randomUUID().toString(), letter = UUID.randomUUID().toString();
        ok(claim(finance, id, "INDEMNITY", "4000", stop("Ordre du client"), null));
        assertThat(JsonPath.<String>read(ok(post(finance, "/api/letters/prepare", "{\"code\":\"INDEMNITY\",\"claimId\":\"" + id + "\"}")), "$.claimId")).isEqualTo(id);
        ok(form(finance, "/api/letters", "letter", "{\"id\":\"" + letter + "\",\"projectId\":\"" + site + "\",\"direction\":\"OUT\",\"datedOn\":\"" + today + "\",\"partyName\":\"MO-A\","
                + "\"subject\":\"Indemnité\",\"body\":\"Bonjour\",\"channel\":\"HAND\",\"claimId\":\"" + id + "\",\"version\":0}", "files", "image/png", 0));
        ok(post(finance, "/api/letters/" + letter + "/issue?version=0", ""));
        ok(form(member("BUREAU", site), "/api/letters/" + letter + "/stamp", "stamp", "{\"on\":\"" + today + "\",\"version\":1}", "file", "image/png", 1));
        assertThat(JsonPath.<String>read(ok(get(finance, API + "/" + id)), "$.state")).isEqualTo("WAITING");
        ok(post(finance, "/api/letters/" + letter + "/cancel", "{\"text\":\"Montant faux\",\"version\":2}"));
        String c = ok(get(finance, API + "/" + id));
        assertThat(JsonPath.<String>read(c, "$.state")).isEqualTo("TO_ASK");
        assertThat(JsonPath.<Object>read(c, "$.askRef")).isNull();
    }

    @Test
    void rights() {
        String stop = stop("Ordre du client"), id = UUID.randomUUID().toString();
        String finance = signIn(user("FINANCE", false)), foreman = member("CHEF_CHANTIER", site);
        assertThat(get(foreman, API).statusCode()).isEqualTo(403);
        ok(claim(finance, id, "INDEMNITY", "4000", stop, null));                                                 // finance follows the payments (CB10)
        assertThat(put(finance, API + "/settings", "{\"updateDays\":120,\"yearDays\":365,\"minAmount\":0,\"answerDays\":30,\"version\":0}").statusCode()).isEqualTo(403);
        assertThat(post(finance, API + "/rates", "{\"startsOn\":\"" + today + "\",\"rate\":7}").statusCode()).isEqualTo(403);
        UUID elsewhere = project("PRJ-B", gerant);
        String neighbour = member("CONDUCTEUR", elsewhere);
        assertThat(JsonPath.<Integer>read(ok(get(neighbour, API)), "$.rows.total")).isZero();
        assertThat(get(neighbour, API + "/" + id).statusCode()).isEqualTo(404);
        assertThat(claim(neighbour, UUID.randomUUID().toString(), "ADVANCE", "5", null, null).statusCode()).isEqualTo(404);
        String other = signIn(company("SOC-B"));
        assertThat(JsonPath.<Integer>read(ok(get(other, API)), "$.rows.total")).isZero();
        assertThat(post(other, API + "/" + id + "/cancel", "{\"reason\":\"essai\",\"version\":0}").statusCode()).isEqualTo(404);
    }

    // ── data ──

    private List<Integer> home() { return JsonPath.read(ok(get(owner, "/api/home")), "$.lines[?(@.code == 'MONEY_TO_CLAIM')].count"); }

    private List<String> kinds() { return JsonPath.read(ok(get(owner, API)), "$.rows.items[*].kind"); }

    private BigDecimal found() { return new BigDecimal(JsonPath.<List<Object>>read(ok(get(owner, API)), "$.rows.items[?(@.state == 'FOUND')].amount").getFirst().toString()); }

    private HttpResponse<String> card(LocalDate offer, String advance, int version) {
        return put(owner, market + "/card", "{\"saved\":true,\"delayValue\":200,\"delayUnit\":\"DAY\",\"startRule\":\"DAY_AFTER\",\"penaltyRate\":1,\"penaltyCap\":5,\"requestDays\":15,\"answerDays\":10,\"reserveDays\":15,"
                + "\"subApproval\":true,\"journalRequired\":true,\"offerOn\":\"" + offer + "\",\"advancePercent\":" + advance + ",\"version\":" + version + "}");
    }

    private HttpResponse<String> claim(String who, String id, String kind, String amount, String stop, String drop) {
        return post(who, API, "{\"id\":\"" + id + "\",\"marketId\":\"" + marketId + "\",\"kind\":\"" + kind + "\",\"amount\":" + amount + ",\"stopId\":" + text(stop) + ",\"dropReason\":" + text(drop) + "}");
    }

    private String stop(String cause) {
        String options = ok(get(owner, "/api/stops/options")), id = UUID.randomUUID().toString();
        String c = JsonPath.<List<String>>read(options, "$.causes[?(@.label == '" + cause + "')].id").getFirst();
        ok(form(owner, "/api/stops", "stop", "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"causeId\":\"" + c + "\",\"startedOn\":\"" + today.minusDays(40) + "\",\"endedOn\":\"" + today.minusDays(36)
                + "\",\"version\":0}", "files", "image/png", 0));
        return id;
    }

    private String bill(int quantity) {
        String key = JsonPath.<List<String>>read(ok(get(owner, market)), "$.lines[*].key").getFirst();
        String id = at(post(owner, market + "/decomptes", "{\"periodEnd\":\"" + today.minusDays(105) + "\",\"lines\":[{\"key\":\"" + key + "\",\"quantity\":" + quantity + "}]}"), "$.id");
        ok(post(owner, "/api/markets/decomptes/" + id + "/issue", "{\"version\":0}"));
        return id;
    }

    private HttpResponse<String> step(String bill, String kind, LocalDate day) {
        return post(owner, "/api/markets/decomptes/" + bill + "/steps", "{\"kind\":\"" + kind + "\",\"day\":\"" + day + "\",\"note\":\"Pièce manquante\"}");
    }

    private void receive(String amount, LocalDate day) {
        UUID bank = id("insert into cash_pot (org_id, type, name, bank_name) values (?, 'BANK', 'BQ-1', 'Banque X') returning id", org);
        jdbc.update("insert into cash_movement (org_id, movement_type, amount, movement_date, to_pot_id, project_id, party_id, money_kind, label, status, created_by) values (?, 'IN', ?::numeric, ?, ?, ?, ?, 'REAL', 'Virement', 'POSTED', ?)",
                org, amount, java.sql.Date.valueOf(day), bank, site, client, gerant);
    }

    private static String text(String v) { return v == null ? "null" : "\"" + v + "\""; }
}
