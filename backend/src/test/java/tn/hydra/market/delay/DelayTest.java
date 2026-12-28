package tn.hydra.market.delay;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.ServerTest;

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T94 (docs/modules/market/delai-et-arrets.md): the contract card, the clock, the orders and the stops, through the real server. Fake data only. */
class DelayTest extends ServerTest {

    private static final String STOPS = "/api/stops";

    private static final String RULES = "{\"requestDays\":8,\"answerDays\":5,\"reserveDays\":10,\"warnDays\":45,\"urgentDays\":%d,\"proofMode\":\"BLOCK\",\"penaltyRate\":0.5,\"penaltyCap\":10,\"startRule\":\"SAME_DAY\",\"version\":0}";

    private final LocalDate today = Words.today();
    private UUID site, client;
    private String owner, market;

    @BeforeEach
    void market() {
        UUID gerant = company("SOC-A");
        site = project("PRJ-A", gerant);
        client = id("insert into party (org_id, type, name) values (?, 'OTHER', 'MO-A') returning id", org);
        UUID v = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'Initial', 'ACTIVE') returning id", org, site);
        jdbc.update("insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price) values (?, ?, '1', 1, 'Pose PEHD DN110', 'ML', 1000, 100)", org, v);
        owner = signIn(gerant);
        market = "/api/markets/" + at(post(owner, "/api/markets", "{\"projectId\":\"" + site + "\",\"partyId\":\"" + client + "\",\"reference\":\"M-1\",\"vatRate\":19,\"retentionRate\":10,"
                + "\"retentionBase\":\"TTC\",\"rsRate\":1.5,\"vatWithholdingRate\":25,\"advanceAmount\":0,\"advanceRecoveryRate\":10}"), "$.id");
    }

    /** The whole story of one contract: card, start, rain, request, acceptance, late. The home page follows. */
    @Test
    void oneContract() {
        assertThat(JsonPath.<Object>read(delay(), "$.card.delayValue")).isNull();
        assertThat(JsonPath.<Boolean>read(delay(), "$.card.saved")).isFalse();
        assertThat(JsonPath.<String>read(delay(), "$.clock.state")).isEqualTo("NO_DELAY");
        ok(card(100, 0));
        assertThat(JsonPath.<String>read(delay(), "$.clock.state")).isEqualTo("NOT_STARTED");
        LocalDate start = today.minusDays(80);
        ok(order("START", start, null, null));
        String d = delay();
        assertThat(JsonPath.<String>read(d, "$.clock.end")).isEqualTo(start.plusDays(100).toString());          // the day after the order
        assertThat(JsonPath.<String>read(d, "$.clock.state")).isEqualTo("SOON");
        assertThat(JsonPath.<Integer>read(d, "$.clock.daysLeft")).isEqualTo(20);
        assertThat(home("CONTRACT_DELAY")).containsExactly(1);
        assertThat(JsonPath.<Integer>read(ok(get(owner, "/api/markets")), "$.rows[0].delay.daysLeft")).isEqualTo(20);

        String foreman = member("CHEF_CHANTIER", site), stop = UUID.randomUUID().toString();
        assertThat(JsonPath.<String>read(declare(foreman, stop, cause("Pluie"), today.minusDays(20), today.minusDays(16), "18.5", 1).body(), "$.state")).isEqualTo("TO_REQUEST");
        assertThat(home("STOP_TODO")).containsExactly(1);
        d = delay();
        assertThat(JsonPath.<Integer>read(d, "$.clock.daysLeft")).isEqualTo(20);                                 // a stop alone gives no day
        assertThat(JsonPath.<String>read(d, "$.clock.hoped")).isEqualTo(start.plusDays(105).toString());

        String asked = ok(form(owner, STOPS + "/" + stop + "/request", "answer", "{\"on\":\"" + today.minusDays(3) + "\",\"text\":\"C-1\",\"version\":0}", "file", "image/png", 1));
        assertThat(JsonPath.<String>read(asked, "$.state")).isEqualTo("WAITING");
        assertThat(JsonPath.<Boolean>read(asked, "$.askedLate")).isTrue();
        assertThat(JsonPath.<Object>read(asked, "$.proof")).isNull();
        assertThat(home("STOP_TODO")).isEmpty();
        String os = at(order("EXTENSION", today.minusDays(1), 5, stop), "$.id");
        d = delay();
        assertThat(JsonPath.<Integer>read(d, "$.clock.daysLeft")).isEqualTo(25);
        assertThat(JsonPath.<String>read(d, "$.stops[0].state")).isEqualTo("ACCEPTED");
        assertThat(JsonPath.<Object>read(d, "$.clock.hoped")).isNull();
        refused(order("EXTENSION", today, 5, stop), 409, "STOP_ANSWERED");
        refused(post(owner, STOPS + "/" + stop + "/cancel", "{\"reason\":\"doublon\",\"version\":1}"), 409, "STOP_ANSWERED");
        ok(post(owner, market + "/orders/" + os + "/cancel", "{\"reason\":\"Saisi deux fois\"}"));
        assertThat(JsonPath.<Integer>read(delay(), "$.clock.daysLeft")).isEqualTo(20);

        ok(card(60, 1));
        d = delay();
        assertThat(JsonPath.<String>read(d, "$.clock.state")).isEqualTo("LATE");
        assertThat(JsonPath.<Integer>read(d, "$.clock.lateDays")).isEqualTo(20);
        assertThat(JsonPath.<Number>read(d, "$.clock.penalty").doubleValue()).isEqualTo(2000);                   // 100 000 × 1 ‰ × 20
        assertThat(JsonPath.<List<Integer>>read(ok(get(owner, "/api/home")), "$.lines[?(@.code == 'CONTRACT_DELAY')].late")).containsExactly(1);
        assertThat(JsonPath.<List<Object>>read(ok(get(owner, "/api/history/MARKET?id=" + market.substring(13))), "$[*]")).isNotEmpty();
    }

    /** DA2: the papers must make sense, before and after a cancellation. */
    @Test
    void theOrders() {
        ok(card(100, 0));
        refused(order("STOP", today.minusDays(5), null, null), 409, "ORDER_SERIES");
        String start = at(order("START", today.minusDays(50), null, null), "$.id");
        refused(order("START", today.minusDays(40), null, null), 409, "ORDER_SERIES");
        String stop = at(order("STOP", today.minusDays(5), null, null), "$.id");
        assertThat(JsonPath.<String>read(delay(), "$.clock.state")).isEqualTo("STOPPED");
        assertThat(JsonPath.<Integer>read(delay(), "$.clock.stoppedDays")).isEqualTo(6);
        refused(post(owner, market + "/orders/" + start + "/cancel", "{\"reason\":\"Erreur\"}"), 409, "ORDER_SERIES");
        refused(post(owner, market + "/orders/" + stop + "/cancel", "{\"reason\":\" \"}"), 400, "REASON_REQUIRED");
        refused(order("EXTENSION", today, null, null), 400, "ORDER_DAYS");
        refused(order("RESTART", today.plusDays(400), null, null), 400, "DATE_FUTURE");
        String restart = at(form(owner, market + "/orders", "order", orderJson("RESTART", today, null, null), "file", "image/png", 1), "$.id");
        assertThat(get(owner, market + "/orders/" + restart + "/file").statusCode()).isEqualTo(200);
        assertThat(get(owner, market + "/orders/" + stop + "/file").statusCode()).isEqualTo(404);
        ok(put(owner, market + "/orders/" + restart + "/reserves", "{\"on\":\"" + today + "\"}"));
        refused(put(owner, market + "/orders/" + restart + "/reserves", "{\"on\":\"" + today.minusDays(1) + "\"}"), 400, "ORDER_RESERVES");
        assertThat(JsonPath.<List<Object>>read(delay(), "$.orders[?(@.reserveDue != null)]")).hasSize(2);
        refused(card(100, 0), 409, "CARD_CHANGED");
    }

    /** T349 (FC8): the acceptance said on « Fin de chantier » stops the clock, and the card changes the same date. */
    @Test
    void oneDateOfAcceptance() {
        ok(card(30, 0));
        ok(order("START", today.minusDays(100), null, null));
        assertThat(JsonPath.<Integer>read(delay(), "$.clock.lateDays")).isEqualTo(70);
        LocalDate accepted = today.minusDays(60);
        ok(put(owner, market + "/closing", "{\"provisionalOn\":\"" + accepted + "\",\"warrantyMonths\":12}"));
        String d = delay();
        assertThat(JsonPath.<String>read(d, "$.clock.state")).isEqualTo("FINISHED");
        assertThat(JsonPath.<Integer>read(d, "$.clock.lateDays")).as("the penalty stops that day").isEqualTo(10);
        assertThat(JsonPath.<String>read(d, "$.card.finishedOn")).isEqualTo(accepted.toString());
        assertThat(home("CONTRACT_DELAY")).isEmpty();
        assertThat(JsonPath.<String>read(ok(get(owner, "/api/markets")), "$.rows[0].delay.state")).isEqualTo("FINISHED");
        refused(card(30, 1), 409, "CARD_CHANGED");                                                              // a card opened before that day would erase it
        String other = "{\"saved\":true,\"delayValue\":30,\"delayUnit\":\"DAY\",\"startRule\":\"DAY_AFTER\",\"penaltyRate\":1,\"penaltyCap\":5,\"requestDays\":15,\"answerDays\":10,\"reserveDays\":15,\"subApproval\":true,"
                + "\"journalRequired\":true,\"version\":2,\"finishedOn\":\"" + accepted.plusDays(1) + "\"}";
        ok(put(owner, market + "/card", other));
        String closing = ok(get(owner, market + "/closing"));
        assertThat(JsonPath.<String>read(closing, "$.provisionalOn")).isEqualTo(accepted.plusDays(1).toString());
        assertThat(JsonPath.<Integer>read(closing, "$.warrantyMonths")).as("the card touches nothing else").isEqualTo(12);
        ok(put(owner, market + "/closing", "{\"provisionalOn\":\"" + today.plusDays(20) + "\"}"));
        assertThat(JsonPath.<String>read(delay(), "$.clock.state")).as("a planned day stops nothing yet").isNotEqualTo("FINISHED");
    }

    /** T349 (RO1): an order waits on the home page until somebody writes reserves, or says there are none; after the last day it is not said. */
    @Test
    void reservesAreAskedInTime() {
        ok(card(100, 0));
        ok(order("START", today.minusDays(50), null, null));
        assertThat(home("ORDER_RESERVES")).as("the last day has passed").isEmpty();
        String stop = at(order("STOP", today.minusDays(5), null, null), "$.id"), restart = at(order("RESTART", today, null, null), "$.id");
        String page = ok(get(owner, "/api/home"));
        assertThat(JsonPath.<List<Integer>>read(page, "$.lines[?(@.code == 'ORDER_RESERVES')].count")).containsExactly(2);
        assertThat(JsonPath.<List<String>>read(page, "$.lines[?(@.code == 'ORDER_RESERVES')].oldest")).containsExactly(today.plusDays(10).toString());
        assertThat(JsonPath.<List<String>>read(page, "$.lines[?(@.code == 'ORDER_RESERVES')].target")).containsExactly(market.substring(13));
        assertThat(JsonPath.<List<Integer>>read(page, "$.lines[?(@.code == 'ORDER_RESERVES')].late")).as("time is left").containsExactly(0);
        jdbc.update("update mkt_service_order set dated_on = ?, received_on = ? where id = ?::uuid", today.minusDays(10), today.minusDays(10), stop);
        assertThat(JsonPath.<List<Integer>>read(ok(get(owner, "/api/home")), "$.lines[?(@.code == 'ORDER_RESERVES')].late")).as("five days left: it comes first").containsExactly(1);
        String finance = signIn(user("FINANCE", false));
        assertThat(JsonPath.<List<Object>>read(ok(get(finance, "/api/home")), "$.lines[?(@.code == 'ORDER_RESERVES')]")).as("only who may write").isEmpty();
        ok(put(owner, market + "/orders/" + stop + "/reserves", "{\"none\":true}"));
        assertThat(JsonPath.<List<Boolean>>read(delay(), "$.orders[?(@.id == '" + stop + "')].noReserve")).containsExactly(true);
        ok(put(owner, market + "/orders/" + restart + "/reserves", "{\"on\":\"" + today + "\"}"));
        assertThat(home("ORDER_RESERVES")).isEmpty();
        ok(put(owner, market + "/orders/" + stop + "/reserves", "{\"on\":\"" + today + "\"}"));                      // a change of mind
        assertThat(JsonPath.<List<Boolean>>read(delay(), "$.orders[?(@.id == '" + stop + "')].noReserve")).containsExactly(false);
        ok(put(owner, market + "/orders/" + stop + "/reserves", "{}"));                                          // said by mistake: it is asked again
        assertThat(home("ORDER_RESERVES")).containsExactly(1);
    }

    /** DA7: two stops on the same days are accepted, and said on both. */
    @Test
    void twoStopsOnTheSameDays() {
        String a = UUID.randomUUID().toString(), b = UUID.randomUUID().toString(), c = UUID.randomUUID().toString();
        assertThat(JsonPath.<Object>read(ok(declare(owner, a, cause("Pluie"), today.minusDays(9), today.minusDays(6), "18.5", 0)), "$.overlap")).isNull();
        assertThat(JsonPath.<Object>read(ok(declare(owner, b, cause("Pluie"), today.minusDays(5), today.minusDays(4), "18.5", 0)), "$.overlap")).as("the day after").isNull();
        assertThat(JsonPath.<String>read(ok(declare(owner, c, cause("Ordre du client"), today.minusDays(4), null, null, 0)), "$.overlap")).startsWith("Pluie, du ").doesNotContain(";");
        assertThat(JsonPath.<String>read(ok(get(owner, STOPS + "/" + b)), "$.overlap")).startsWith("Ordre du client, du ").endsWith("encore arrêté");
        ok(post(owner, STOPS + "/" + c + "/cancel", "{\"reason\":\"Doublon\",\"version\":0}"));
        assertThat(JsonPath.<Object>read(ok(get(owner, STOPS + "/" + b)), "$.overlap")).isNull();
    }

    /** DA7 to DA9: sent twice from a phone it is one stop; wrong dates and files are refused; an answer is undone step by step. */
    @Test
    void theStops() {
        String stop = UUID.randomUUID().toString(), rain = cause("Pluie"), ours = cause("Panne, matériel ou personnel de l'entreprise");
        ok(declare(owner, stop, rain, today.minusDays(3), null, null, 0));
        ok(declare(owner, stop, rain, today.minusDays(3), null, null, 0));
        assertThat(JsonPath.<Integer>read(ok(get(owner, STOPS)), "$.total")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(ok(get(owner, STOPS)), "$.items[0].days")).isEqualTo(4);
        refused(declare(owner, UUID.randomUUID().toString(), rain, today.plusDays(1), null, null, 0), 400, "DATE_FUTURE");
        refused(declare(owner, UUID.randomUUID().toString(), rain, today, today.minusDays(1), null, 0), 400, "STOP_DATES");
        refused(form(owner, STOPS + "/" + stop + "/files?kind=PROOF", "x", null, "file", "text/html", 1), 400, "INVALID_PHOTO_TYPE");
        ok(form(owner, STOPS + "/" + stop + "/files?kind=PROOF", "x", null, "file", "image/png", 1));
        String file = at(get(owner, STOPS + "/" + stop), "$.files[0].id");
        assertThat(get(owner, STOPS + "/" + stop + "/files/" + file).statusCode()).isEqualTo(200);

        String no = "{\"on\":\"" + today + "\",\"text\":\"Pluie normale\",\"version\":%d}";
        refused(form(owner, STOPS + "/" + stop + "/refuse", "answer", no.formatted(0), "file", "image/png", 0), 409, "STOP_NOT_ASKED");
        ok(form(owner, STOPS + "/" + stop + "/request", "answer", no.formatted(0), "file", "image/png", 0));
        refused(put(owner, STOPS + "/" + stop, stopJson(stop, ours, today.minusDays(3), today, null, 1)), 400, "STOP_CAUSE_ASKED");
        assertThat(JsonPath.<String>read(ok(form(owner, STOPS + "/" + stop + "/refuse", "answer", no.formatted(1), "file", "image/png", 1)), "$.state")).isEqualTo("REFUSED");
        refused(put(owner, STOPS + "/" + stop, stopJson(stop, rain, today.minusDays(3), today, null, 2)), 409, "STOP_REFUSED");
        assertThat(JsonPath.<String>read(ok(post(owner, STOPS + "/" + stop + "/undo?version=2", null)), "$.state")).isEqualTo("WAITING");
        assertThat(JsonPath.<String>read(ok(post(owner, STOPS + "/" + stop + "/undo?version=3", null)), "$.state")).isEqualTo("TO_REQUEST");
        refused(put(owner, STOPS + "/" + stop, stopJson(stop, rain, today.minusDays(3), today, null, 1)), 409, "STOP_CHANGED");
        ok(put(owner, STOPS + "/" + stop, stopJson(stop, ours, today.minusDays(3), today, null, 4)));
        refused(form(owner, STOPS + "/" + stop + "/request", "answer", no.formatted(5), "file", "image/png", 0), 409, "STOP_NOT_CLAIMABLE");
        ok(delete(owner, STOPS + "/" + stop + "/files/" + file));
        assertThat(get(owner, STOPS + "/export").statusCode()).isEqualTo(200);
        assertThat(JsonPath.<Integer>read(ok(get(owner, STOPS + "?q=prj%20panne")), "$.total")).isEqualTo(1);
        assertThat(JsonPath.<Integer>read(ok(get(owner, STOPS + "?state=WAITING")), "$.total")).isZero();
        assertThat(get(owner, "/api/history/STOP?id=" + stop).statusCode()).isEqualTo(200);
        ok(post(owner, STOPS + "/" + stop + "/cancel", "{\"reason\":\"Erreur de chantier\",\"version\":5}"));
        assertThat(get(owner, STOPS + "/" + stop).statusCode()).isEqualTo(404);
    }

    /** DA10: the company changes its rules and its causes, and « bloquer » really blocks. */
    @Test
    void theRulesOfTheCompany() {
        refused(put(owner, STOPS + "/settings", RULES.formatted(50)), 400, "DELAY_ALERTS");
        ok(put(owner, STOPS + "/settings", RULES.formatted(20)));
        refused(put(owner, STOPS + "/settings", RULES.formatted(20)), 409, "DELAY_SETTINGS_CHANGED");
        assertThat(JsonPath.<Integer>read(delay(), "$.card.requestDays")).isEqualTo(8);
        String stop = UUID.randomUUID().toString(), ask = "{\"on\":\"" + today + "\",\"version\":0}";
        ok(declare(owner, stop, cause("Pluie"), today.minusDays(3), null, null, 1));
        refused(form(owner, STOPS + "/" + stop + "/request", "answer", ask, "file", "image/png", 0), 409, "STOP_NO_PROOF");
        ok(put(owner, STOPS + "/" + stop, stopJson(stop, cause("Pluie"), today.minusDays(3), null, "12", 0)));
        ok(form(owner, STOPS + "/" + stop + "/request", "answer", ask.replace(":0", ":1"), "file", "image/png", 0));
        refused(post(owner, STOPS + "/causes", "{\"label\":\"pluie\",\"claimable\":true,\"weather\":false,\"byClient\":false,\"active\":true}"), 409, "STOP_CAUSE_EXISTS");
        String mine = at(post(owner, STOPS + "/causes", "{\"label\":\"Crue de l'oued\",\"claimable\":true,\"weather\":false,\"byClient\":false,\"active\":true}"), "$.id");
        ok(put(owner, STOPS + "/causes/" + mine, "{\"label\":\"Crue de l'oued\",\"claimable\":true,\"weather\":false,\"byClient\":false,\"active\":false}"));
        refused(declare(owner, UUID.randomUUID().toString(), mine, today, null, null, 0), 400, "STOP_CAUSE");
        assertThat(get(owner, "/api/history/COMPANY").statusCode()).isEqualTo(200);
    }

    /** AC-05: the site declares and never sees the money; another chantier and another company see nothing. */
    @Test
    void rights() {
        String stop = UUID.randomUUID().toString(), rain = cause("Pluie"), foreman = member("CHEF_CHANTIER", site);
        ok(declare(foreman, stop, rain, today, null, null, 1));
        assertThat(get(foreman, market + "/delay").statusCode()).isEqualTo(403);
        assertThat(form(foreman, STOPS + "/" + stop + "/request", "answer", "{\"on\":\"" + today + "\",\"version\":0}", "file", "image/png", 0).statusCode()).isEqualTo(403);
        assertThat(put(foreman, STOPS + "/settings", RULES.formatted(20)).statusCode()).isEqualTo(403);
        assertThat(JsonPath.<List<Object>>read(ok(get(foreman, "/api/home")), "$.lines[?(@.code == 'STOP_TODO')]")).isEmpty();
        String finance = signIn(user("FINANCE", false));
        assertThat(JsonPath.<Integer>read(ok(get(finance, STOPS)), "$.total")).isEqualTo(1);
        assertThat(JsonPath.<Boolean>read(ok(get(finance, market + "/delay")), "$.canWrite")).isFalse();
        assertThat(card(finance, 100, 0).statusCode()).isEqualTo(403);
        assertThat(declare(finance, UUID.randomUUID().toString(), rain, today, null, null, 0).statusCode()).isEqualTo(403);
        assertThat(get(signIn(user("QA", false)), STOPS).statusCode()).isEqualTo(403);
        UUID elsewhere = project("PRJ-B", UUID.fromString(jdbc.queryForObject("select id::text from app_user where org_id = ? and is_owner", String.class, org)));
        String neighbour = member("CONDUCTEUR", elsewhere);
        assertThat(JsonPath.<Integer>read(ok(get(neighbour, STOPS)), "$.total")).isZero();
        assertThat(get(neighbour, STOPS + "/" + stop).statusCode()).isEqualTo(404);
        assertThat(get(neighbour, market + "/delay").statusCode()).isEqualTo(404);
        refused(declare(neighbour, UUID.randomUUID().toString(), rain, today, null, null, 0), 400, "STOP_PROJECT");
        String other = signIn(company("SOC-B"));
        assertThat(get(other, STOPS + "/" + stop).statusCode()).isEqualTo(404);
        assertThat(get(other, market + "/delay").statusCode()).isEqualTo(404);
        assertThat(card(other, 100, 0).statusCode()).isEqualTo(404);
        assertThat(post(other, STOPS + "/" + stop + "/cancel", "{\"reason\":\"essai\",\"version\":0}").statusCode()).isEqualTo(404);
    }

    // ── data ──

    private String delay() { return ok(get(owner, market + "/delay")); }

    private List<Integer> home(String code) { return JsonPath.read(ok(get(owner, "/api/home")), "$.lines[?(@.code == '" + code + "')].count"); }

    private String cause(String label) {
        return JsonPath.<List<String>>read(ok(get(owner, STOPS + "/options")), "$.causes[?(@.label == \"" + label + "\")].id").getFirst();
    }

    private HttpResponse<String> card(int days, int version) { return card(owner, days, version); }

    private HttpResponse<String> card(String who, int days, int version) {
        return put(who, market + "/card", "{\"saved\":true,\"delayValue\":" + days + ",\"delayUnit\":\"DAY\",\"startRule\":\"DAY_AFTER\",\"penaltyRate\":1,\"penaltyCap\":5,\"requestDays\":15,\"answerDays\":10,\"reserveDays\":15,"
                + "\"subApproval\":true,\"journalRequired\":true,\"version\":" + version + "}");
    }

    private HttpResponse<String> order(String kind, LocalDate day, Integer days, String stop) {
        return form(owner, market + "/orders", "order", orderJson(kind, day, days, stop), "file", "image/png", 0);
    }

    private static String orderJson(String kind, LocalDate day, Integer days, String stop) {
        return "{\"kind\":\"" + kind + "\",\"paper\":\"OS\",\"number\":\"1\",\"datedOn\":\"" + day + "\",\"receivedOn\":\"" + day + "\",\"effectiveOn\":\"" + day + "\",\"days\":" + days
                + ",\"stopId\":" + (stop == null ? null : "\"" + stop + "\"") + "}";
    }

    private HttpResponse<String> declare(String who, String id, String cause, LocalDate first, LocalDate last, String rain, int files) {
        return form(who, STOPS, "stop", stopJson(id, cause, first, last, rain, 0), "files", "image/png", files);
    }

    private String stopJson(String id, String cause, LocalDate first, LocalDate last, String rain, int version) {
        return "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"causeId\":\"" + cause + "\",\"startedOn\":\"" + first + "\",\"endedOn\":" + (last == null ? null : "\"" + last + "\"")
                + ",\"rainMm\":" + rain + ",\"version\":" + version + "}";
    }
}
