package tn.hydra.notice.push;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tn.hydra.support.WebCompany;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/** T184 (docs/modules/platform/prevenu.md): the five things through the real server and database, with a false service of notices. The clock is off: the test says « look ». */
class PushJobTest extends WebCompany {

    private static final String PATH = "/api/notices/push", VOICES = "/api/voices";
    private static final FalsePushService SERVICE = new FalsePushService();

    @DynamicPropertySource
    static void config(DynamicPropertyRegistry r) {
        r.add("hydra.jobs", () -> "false");
        r.add("hydra.push.key", () -> "invented secret of the tests");
        r.add("hydra.push.instead", SERVICE::url);
    }

    @Autowired private PushJob job;

    private String lead, office;
    private UUID leadId, officeId;

    @BeforeEach
    void people() {
        SERVICE.notices.clear();
        SERVICE.answers.clear();
        SERVICE.answer = 201;
        SERVICE.sendsTo = null;
        jdbc.update("delete from push_device");
        leadId = person("TEAM_LEAD");
        lead = signIn(leadId);
        officeId = person("BUREAU");
        office = signIn(officeId);
        hours("00:00", "23:59", true);
    }

    // ── what is told ──

    @Test
    void anUrgentMessage_isToldToWhoListens_withoutAnyName() {
        FalsePushService.Browser desk = yes(office), chef = yes(lead);
        say("\"urgent\":true", "Il manque six coudes");
        look();
        look();
        assertThat(SERVICE.to(desk)).containsExactly("{\"text\":\"Un message urgent attend.\",\"page\":\"/a-ecouter\"}");
        assertThat(SERVICE.to(chef)).as("who said it is not told of it").isEmpty();
        assertThat(SERVICE.notices.getFirst().urgency()).isEqualTo("high");
        assertThat(SERVICE.notices.getFirst().signature()).startsWith("vapid t=").endsWith("k=" + text(ok(get(office, PATH)), "$.key"));
        assertThat(jdbc.queryForList("select distinct item from notice_sent where org_id = ?", String.class, org).toString()).doesNotContain("coudes", "PRJ");
    }

    @Test
    void aMessageThatCanWait_saysNothing_andOneAlreadyHeardNeither() {
        FalsePushService.Browser desk = yes(office);
        say("\"urgent\":false", "Pour la semaine prochaine");
        String heard = say("\"urgent\":true", "Vite");
        ok(post(office, VOICES + "/" + heard + "/take", "{}"));
        look();
        assertThat(SERVICE.to(desk)).isEmpty();
    }

    @Test
    void theQuestion_theReply_andTheAnswer_eachToThePersonWhoWaits() {
        String m = say("\"urgent\":false", "Il manque des coudes");
        FalsePushService.Browser desk = yes(office), chef = yes(lead);
        ok(words(office, m, "ask", "Quel diamètre ?"));
        look();
        assertThat(texts(chef)).containsExactly("Une question vous attend.");
        ok(words(lead, m, "reply", "Du 110"));
        look();
        assertThat(texts(desk)).containsExactly("Une réponse vous attend.");
        ok(words(office, m, "answer", "Demain matin"));
        look();
        assertThat(texts(chef)).as("ten minutes are not over").hasSize(1);
        tenMinutes();
        look();
        assertThat(texts(chef)).containsExactly("Une question vous attend.", "Une réponse vous attend.");
        assertThat(texts(desk)).hasSize(1);
    }

    @Test
    void aPaymentToDecide_toWhoDecides_andTheRefusalToWhoAsked() {
        String money = signIn(person("FINANCE"));
        FalsePushService.Browser boss = yes(gerant), desk = yes(money);
        UUID supplier = party("SUPPLIER", "ST-1");
        ok(post(money, "/api/cash/operations", "{\"key\":\"" + UUID.randomUUID() + "\",\"kind\":\"OUT\",\"send\":true,\"fromPotId\":\"" + bank + "\",\"amount\":900,\"date\":\"" + today + "\",\"projectId\":\"" + site
                + "\",\"partyId\":\"" + supplier + "\",\"label\":\"Travaux\",\"paymentMode\":\"CHEQUE\",\"paymentRef\":\"0001\",\"noInvoiceReason\":\"Avance\"}"));
        look();
        assertThat(SERVICE.notices).as("his own draft is not news for him").isEmpty();
        approve(id("select id from cash_movement where org_id = ? and amount = 900", org).toString(), "CASH_MOVEMENT", money);
        look();
        assertThat(texts(boss)).containsExactly("Un paiement attend votre décision.");
        String s = ok(get(gerant, "/api/my-actions?size=100&type=CASH_MOVEMENT"));
        ok(post(gerant, "/api/processes/" + text(s, "$.items[0].instanceId") + "/steps/" + text(s, "$.items[0].stepInstanceId") + "/reject", "{\"comment\":\"Pas ce mois-ci\"}"));
        look();
        assertThat(texts(desk)).containsExactly("Une de vos demandes a été refusée.");
        assertThat(texts(boss)).hasSize(1);
    }

    @Test
    void twoServersAtTheSameMoment_tellOnce() throws Exception {
        FalsePushService.Browser desk = yes(office);
        say("\"urgent\":true", "Un");
        CyclicBarrier together = new CyclicBarrier(4);
        try (ExecutorService servers = Executors.newFixedThreadPool(4)) {
            for (Future<?> f : IntStream.range(0, 4).mapToObj(i -> servers.submit(() -> { together.await(); look(); return i; })).toList()) f.get(30, TimeUnit.SECONDS);
        }
        assertThat(texts(desk)).containsExactly("Un message urgent attend.");
    }

    @Test
    void severalThings_leaveTogether() {
        FalsePushService.Browser desk = yes(office);
        say("\"urgent\":true", "Un");
        look();
        say("\"urgent\":true", "Deux");
        say("\"urgent\":true", "Trois");
        look();
        assertThat(texts(desk)).hasSize(1);
        tenMinutes();
        look();
        assertThat(texts(desk)).containsExactly("Un message urgent attend.", "2 messages urgents attendent.");
    }

    @Test
    void atNight_onlyADanger_andTheRestAtTheOpening() {
        FalsePushService.Browser desk = yes(office);
        String now = java.time.LocalTime.now(java.time.ZoneId.of("Africa/Tunis")).getHour() < 12 ? "20:00" : "06:00";
        hours(now, now.equals("20:00") ? "21:00" : "07:00", true);
        say("\"urgent\":true", "Il manque des coudes");
        look();
        assertThat(texts(desk)).isEmpty();
        say("\"kind\":\"DANGER\"", "La tranchée bouge");
        look();
        assertThat(texts(desk)).containsExactly("Un danger est signalé. Écoutez-le maintenant.");
        hours("00:00", "23:59", true);
        tenMinutes();
        look();
        assertThat(texts(desk)).containsExactly("Un danger est signalé. Écoutez-le maintenant.", "Un message urgent attend.");
    }

    // ── who is never told ──

    @Test
    void nothingFromBeforeTheYes_norWhenTheCompanySaysNo_norWhenAway() {
        say("\"urgent\":true", "Avant");
        FalsePushService.Browser desk = yes(office);
        look();
        assertThat(texts(desk)).isEmpty();
        ok(put(gerant, PATH + "/settings", "{\"on\":false,\"from\":\"07:00\",\"to\":\"19:00\",\"sunday\":false}"));
        say("\"urgent\":true", "Pendant");
        look();
        assertThat(texts(desk)).isEmpty();
        hours("00:00", "23:59", true);
        jdbc.update("update app_user set absent_until = current_date + 2 where id = ?", officeId);
        look();
        assertThat(texts(desk)).isEmpty();
    }

    @Test
    void anotherCompany_andAnotherChantier_areToldNothing() {
        String stranger = stranger();
        FalsePushService.Browser there = yes(stranger);
        UUID elsewhere = user("CHEF_CHANTIER", false);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", otherSite, elsewhere);
        FalsePushService.Browser other = yes(signIn(elsewhere)), desk = yes(office);
        say("\"urgent\":true", "Vite");
        look();
        assertThat(texts(desk)).hasSize(1);
        assertThat(texts(there)).isEmpty();
        assertThat(texts(other)).isEmpty();
        // Nobody sees or removes the device of another.
        String mine = text(ok(get(office, PATH)), "$.devices[0].id");
        for (String who : List.of(stranger, lead)) {
            refused(delete(who, PATH + "/devices/" + mine), 404, "DEVICE_NOT_FOUND");
            assertThat(JsonPath.<Object>read(ok(post(who, PATH + "/here", "{\"endpoint\":\"" + desk.address() + "\"}")), "$.device")).isNull();
        }
        assertThat(ok(get(office, PATH))).doesNotContain(desk.address(), "p256dh");
        assertThat(get(lead, PATH + "/settings").statusCode()).isEqualTo(403);
        assertThat(put(lead, PATH + "/settings", "{}").statusCode()).isEqualTo(403);
    }

    @Test
    void signedOut_nothingMore_andOnlyOnThisDevice() {
        FalsePushService.Browser desk = yes(office);
        String phone = signIn(officeId);
        FalsePushService.Browser second = yes(phone);
        ok(post(office, "/api/auth/logout", "{}"));
        say("\"urgent\":true", "Vite");
        look();
        assertThat(texts(desk)).isEmpty();
        assertThat(texts(second)).hasSize(1);
        ok(post(phone, "/api/me/sessions/revoke-others", "{}"));
        assertThat(devices()).as("ended sessions are told nothing; this one says yes again by itself").isZero();
    }

    /** The same browser, another person: the first one is told nothing more there. The same person twice: one line. */
    @Test
    void aBrowserBelongsToOnePerson() {
        FalsePushService.Browser b = yes(office);
        ok(post(office, PATH + "/devices", b.json()));
        assertThat(devices()).isEqualTo(1);
        ok(post(lead, PATH + "/devices", b.json()));
        assertThat(devices()).isEqualTo(1);
        assertThat(JsonPath.<Object>read(ok(post(office, PATH + "/here", "{\"endpoint\":\"" + b.address() + "\"}")), "$.device")).isNull();
        ok(post(stranger(), PATH + "/devices", b.json()));
        assertThat(jdbc.queryForObject("select count(*) from push_device", Integer.class)).isEqualTo(1);
    }

    /** Removed from the list by another device: silent at once, and it learns it at its next visit. */
    @Test
    void removedFromTheList_isSilent_andKnowsIt() {
        FalsePushService.Browser lost = yes(office);
        String other = signIn(officeId);
        ok(delete(other, PATH + "/devices/" + text(ok(get(other, PATH)), "$.devices[0].id")));
        assertThat(JsonPath.<List<Object>>read(ok(get(other, PATH)), "$.devices")).isEmpty();
        say("\"urgent\":true", "Vite");
        look();
        assertThat(texts(lost)).isEmpty();
        String here = "{\"endpoint\":\"" + lost.address() + "\"}";
        assertThat(ok(post(office, PATH + "/here", here))).isEqualTo("{\"device\":null,\"stopped\":true}");
        assertThat(ok(post(office, PATH + "/here", here))).isEqualTo("{\"device\":null,\"stopped\":false}");
        ok(post(office, PATH + "/devices", lost.json()));
        assertThat(devices()).isEqualTo(1);
    }

    // ── what goes wrong ──

    @Test
    void theServiceIsDown_theActIsKept_threeTriesThenNoMore() {
        FalsePushService.Browser desk = yes(office);
        SERVICE.answer = 503;
        String m = say("\"urgent\":true", "Vite");
        for (int turn = 0; turn < 6; turn++) {
            look();
            assertThat(texts(desk)).isEmpty();
            jdbc.update("update notice_sent set last_try = last_try - interval '5 minutes' where org_id = ?", org);
        }
        assertThat(jdbc.queryForMap("select state, tries from notice_sent where org_id = ?", org)).containsEntry("state", "FAILED").containsEntry("tries", 3);
        SERVICE.answer = 201;
        look();
        assertThat(texts(desk)).as("given up").isEmpty();
        assertThat(ok(get(office, "/api/my-actions?type=VOICE"))).contains(m);
        say("\"urgent\":true", "Encore");
        look();
        assertThat(texts(desk)).containsExactly("Un message urgent attend.");
    }

    @Test
    void theServiceIsBackAfterAMinute_toldOnce() {
        FalsePushService.Browser desk = yes(office);
        SERVICE.answer = 500;
        say("\"urgent\":true", "Vite");
        look();
        SERVICE.answer = 201;
        look();
        assertThat(texts(desk)).as("not in the same minute").isEmpty();
        jdbc.update("update notice_sent set last_try = last_try - interval '2 minutes' where org_id = ?", org);
        look();
        look();
        assertThat(texts(desk)).hasSize(1);
    }

    @Test
    void aDeviceThatIsGone_isForgotten_theOtherOneIsTold() {
        FalsePushService.Browser old = yes(office), now = yes(office);
        SERVICE.answers.put(old.address(), 410);
        say("\"urgent\":true", "Vite");
        look();
        assertThat(texts(now)).hasSize(1);
        assertThat(devices()).isEqualTo(1);
    }

    /** The service sends elsewhere: the server does not follow. */
    @Test
    void aRedirection_isNotFollowed() {
        FalsePushService trap = new FalsePushService();
        yes(office);
        SERVICE.answer = 307;
        SERVICE.sendsTo = trap.url();
        say("\"urgent\":true", "Vite");
        look();
        assertThat(trap.notices).isEmpty();
        assertThat(jdbc.queryForObject("select state from notice_sent where org_id = ?", String.class, org)).isEqualTo("FAILED");
    }

    @Test
    void anAddressOutsideTheList_orFalseKeys_areRefused() {
        FalsePushService.Browser b = SERVICE.browser();
        for (String no : List.of("http://fcm.googleapis.com/a/b/c", "https://127.0.0.1:5432/aaaaaaa", "https://example.test/aaaaaaaaaa", "https://fcm.googleapis.com@example.test/a")) {
            refused(post(office, PATH + "/devices", b.json().replace(b.address(), no)), 400, "PUSH_SERVICE");
        }
        refused(post(office, PATH + "/devices", "{}"), 400, "PUSH_SERVICE");
        String key = PushKeys.b64(b.raw());
        for (String no : List.of(key.substring(1), key.substring(0, key.length() - 4) + "AAAA", "", "é")) refused(post(office, PATH + "/devices", b.json().replace(key, no)), 400, "PUSH_KEYS");
        refused(post(office, PATH + "/devices", "{\"endpoint\":\"" + b.address() + "\"}"), 400, "PUSH_KEYS");
        assertThat(devices()).isZero();
    }

    @Test
    void essayer_andTheHoursOfTheCompany() {
        refused(post(office, PATH + "/try", "{}"), 409, "PUSH_FAILED");
        FalsePushService.Browser desk = yes(office);
        hours("07:00", "07:30", false);
        ok(post(office, PATH + "/try", "{}"));
        assertThat(texts(desk)).containsExactly("Essai réussi : vous serez prévenu ici.");
        assertThat(num(ok(get(gerant, PATH + "/settings")), "$.people")).isEqualByComparingTo("1");
        refused(put(gerant, PATH + "/settings", "{\"on\":true,\"from\":\"19:00\",\"to\":\"07:00\",\"sunday\":false}"), 400, "NOTICE_HOUR");
        refused(put(gerant, PATH + "/settings", "{\"on\":true}"), 400, "NOTICE_REQUIRED");
        for (int i = 0; i < 12; i++) yes(office);
        assertThat(devices()).isEqualTo(10);
    }

    // ── the words of this story ──

    private UUID person(String role) {
        UUID who = user(role, false);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, who);
        return who;
    }

    private FalsePushService.Browser yes(String session) {
        FalsePushService.Browser b = SERVICE.browser();
        ok(post(session, PATH + "/devices", b.json()));
        return b;
    }

    private void look() { job.turn(Instant.now()); }

    private void tenMinutes() { jdbc.update("update notice_sent set last_try = last_try - interval '10 minutes' where org_id = ?", org); }

    private void hours(String from, String to, boolean sunday) { ok(put(gerant, PATH + "/settings", "{\"on\":true,\"from\":\"" + from + "\",\"to\":\"" + to + "\",\"sunday\":" + sunday + "}")); }

    private String say(String how, String note) {
        String id = UUID.randomUUID().toString();
        ok(form(lead, VOICES, "message", "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"source\":\"SAID\"," + how + ",\"note\":\"" + note + "\"}", "files", List.of()));
        return id;
    }

    private java.net.http.HttpResponse<String> words(String who, String m, String what, String text) { return form(who, VOICES + "/" + m + "/" + what, "words", "{\"text\":\"" + text + "\"}", "files", List.of()); }

    private List<String> texts(FalsePushService.Browser b) { return SERVICE.to(b).stream().map(n -> JsonPath.<String>read(n, "$.text")).toList(); }

    private int devices() { return jdbc.queryForObject("select count(*) from push_device where org_id = ?", Integer.class, org); }
}
