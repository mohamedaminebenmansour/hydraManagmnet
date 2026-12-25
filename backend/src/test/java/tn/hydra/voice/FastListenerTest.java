package tn.hydra.voice;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.exception.BadRequestException;
import tn.hydra.support.WebCompany;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** T185 (docs/modules/field/ecouter-vite.md): give a message, known speakers, what was asked before, the private number. Invented data only. */
class FastListenerTest extends WebCompany {

    private static final String PATH = "/api/voices", PHONE = "20 123 456";

    private String lead, foreman, office;
    private UUID leadId, foremanId, officeId, sub;

    @BeforeEach
    void people() {
        leadId = person("TEAM_LEAD");
        lead = signIn(leadId);
        foremanId = person("CHEF_CHANTIER");
        foreman = signIn(foremanId);
        officeId = person("BUREAU");
        office = signIn(officeId);
        sub = party("SUB", "ST-A");
        jdbc.update("insert into sub_contract (org_id, reference, title, project_id, party_id, signed_on, supply_rule, created_by) values (?, 'CT-1', 'Pose', ?, ?, current_date, 'ASK', ?)", org, site, sub, gerantId);
    }

    // ── EV-3: « Confier à… » ──

    @Test
    void given_waitsForThatPersonAlone_withTheWord() {
        String m = call("\"senderId\":\"" + leadId + "\"", "Il manque des coudes");
        ok(give(office, m, foremanId, "Tu connais ce regard"));
        ok(give(office, m, foremanId, "pressé deux fois"));
        assertThat(List.of(waiting(office), waiting(foreman))).containsExactly(0, 1);
        String d = ok(get(foreman, PATH + "/" + m));
        assertThat(List.of(text(d, "$.given.by"), text(d, "$.given.word"), text(d, "$.row.where"))).containsExactly(name(officeId), "Tu connais ce regard",
                "Confié à " + name(foremanId) + " par " + name(officeId) + ", pas encore écouté.");
        assertThat(JsonPath.<Boolean>read(d, "$.given.mine")).isTrue();
        assertThat(JsonPath.<Boolean>read(ok(get(office, PATH)), "$.items[0].taken")).isTrue();
        assertThat(events(m, "VOICE_GIVEN")).isEqualTo(1);
        // The office changes its mind: it takes it back, and the gift is over.
        refused(need(office, m, "3 vannes"), 409, "MESSAGE_HELD");
        ok(post(office, PATH + "/" + m + "/take?instead=true", "{}"));
        assertThat(JsonPath.<Object>read(ok(get(office, PATH + "/" + m)), "$.given")).isNull();
        ok(give(office, m, foremanId, ""));
        ok(post(foreman, PATH + "/" + m + "/take", "{}"));                               // he hears it: still given by the office
        assertThat(where(lead, m)).isEqualTo("Confié à " + name(foremanId) + " par " + name(officeId) + ".");
        ok(need(foreman, m, "3 vannes"));
        refused(give(foreman, m, officeId, ""), 409, "MESSAGE_ENDED");
    }

    @Test
    void given_onlyToWhoListensHere_andOnlyByWhoHasIt() {
        String m = call("\"senderId\":\"" + leadId + "\"", "Il manque des coudes");
        for (UUID nobody : List.of(leadId, officeId, user("CHEF_CHANTIER", false), userOf(stranger()))) refused(give(office, m, nobody, ""), 400, "LISTENER_UNKNOWN");
        assertThat(give(lead, m, officeId, "").statusCode()).isEqualTo(403);
        ok(post(foreman, PATH + "/" + m + "/take", "{}"));
        refused(give(office, m, person("BUREAU"), ""), 409, "MESSAGE_HELD");
        // Away: the message goes to the others, it is never lost.
        ok(give(foreman, m, officeId, ""));
        jdbc.update("update app_user set absent_until = current_date + 3 where id = ?", officeId);
        assertThat(waiting(foreman)).isEqualTo(1);
    }

    // ── EV-4: who speaks ──

    @Test
    void aPersonOfASubcontractor_metOnce_isProposedWithHisTeamAndHisSite() {
        String m = call("\"partyId\":\"" + sub + "\",\"senderName\":\"Le chef\"", "6 coudes");
        assertThat(text(ok(get(office, PATH + "/" + m)), "$.row.sender")).isEqualTo("Le chef (ST-A)");
        assertThat(ok(get(office, "/api/my-actions?type=VOICE"))).contains("Le chef (ST-A)");
        String s = ok(get(office, PATH + "/start"));
        assertThat(JsonPath.<List<String>>read(s, "$.senders[?(@.label == 'Le chef')].party")).containsExactly("ST-A");
        assertThat(JsonPath.<List<String>>read(s, "$.senders[?(@.label == 'Le chef')].partyId")).containsExactly(sub.toString());
        assertThat(JsonPath.<List<String>>read(s, "$.senders[?(@.label == 'Le chef')].projectId")).containsExactly(site.toString());
        assertThat(num(ok(get(office, PATH + "?who=" + sub)), "$.total")).isEqualByComparingTo("1");
        refused(receive("\"senderId\":\"" + leadId + "\",\"senderName\":\"Le chef\"", "6 coudes"), 400, "SENDER_REQUIRED");
    }

    /** The wrong person was chosen: corrected before anything is made, never for a person who spoke in HYDRA. */
    @Test
    void theWrongPerson_isCorrected() {
        String m = call("\"senderName\":\"Un voisin\"", "6 coudes");
        ok(post(office, PATH + "/" + m + "/correct", "{\"who\":{\"partyId\":\"" + sub + "\",\"senderName\":\"Le chef\"}}"));
        assertThat(text(ok(get(office, PATH + "/" + m)), "$.row.sender")).isEqualTo("Le chef (ST-A)");
        refused(post(office, PATH + "/" + m + "/correct", "{\"who\":{}}"), 400, "SENDER_REQUIRED");
        ok(need(office, m, "6 coudes", false));
        refused(post(office, PATH + "/" + m + "/correct", "{\"who\":{\"senderName\":\"Autre\"}}"), 409, "ALREADY_MADE");
        String id = UUID.randomUUID().toString();
        ok(form(lead, PATH, "message", "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"source\":\"SAID\",\"note\":\"6 coudes\"}", "files", List.of()));
        refused(post(office, PATH + "/" + id + "/correct", "{\"who\":{\"senderName\":\"Autre\"}}"), 409, "SAID_ALONE");
    }

    // ── EV-5, EV-6: what was asked before ──

    @Test
    void whatThisPersonAskedBefore_isShown_neverOfAnother() {
        String chef = "\"partyId\":\"" + sub + "\",\"senderName\":\"Le chef\"", first = call(chef, "6 coudes"), other = call("\"senderName\":\"Un voisin\"", "Une cabane");
        ok(need(office, first, "6 coudes DN 110"));
        ok(need(office, other, "Une cabane"));
        String again = call(chef, "Et mes coudes ?"), help = ok(get(office, PATH + "/" + again + "/help"));
        assertThat(JsonPath.<List<String>>read(help, "$.maybe[*].title")).containsExactly("6 coudes DN 110");
        assertThat(JsonPath.<List<String>>read(help, "$.asked[*].what")).containsExactly("6 coudes DN 110");
        assertThat(JsonPath.<List<String>>read(help, "$.people[*].id")).contains(foremanId.toString()).doesNotContain(officeId.toString(), leadId.toString());
        // Older than the days of the company: no longer « maybe », still in the last things asked.
        jdbc.update("update site_request set created_at = now() - interval '9 days' where org_id = ?", org);
        assertThat(JsonPath.<List<String>>read(ok(get(office, PATH + "/" + again + "/help")), "$.maybe[*].title")).isEmpty();
        ok(put(gerant, PATH + "/settings", "{\"againDays\":10}"));
        ok(put(gerant, PATH + "/settings", "{\"usualHours\":20}"));                       // not said: unchanged
        help = ok(get(office, PATH + "/" + again + "/help"));
        assertThat(JsonPath.<List<String>>read(help, "$.maybe[*].title")).containsExactly("6 coudes DN 110");
        assertThat(num(help, "$.againDays")).isEqualByComparingTo("10");
        refused(put(gerant, PATH + "/settings", "{\"againDays\":90}"), 400, "DAYS");
        // « C'est la même »: one request, two messages.
        ok(post(office, PATH + "/" + again + "/join", "{\"id\":\"" + text(help, "$.maybe[0].id") + "\"}"));
        assertThat(jdbc.queryForObject("select count(*) from site_request where org_id = ?", Integer.class, org)).isEqualTo(2);
    }

    @Test
    void theSameThing_askedByAnother_isSaidWhileTheFormIsOpen() {
        UUID item = UUID.randomUUID();
        jdbc.update("insert into stock_item (id, org_id, code, name, uom, created_by) values (?, ?, 'C110', 'Coude DN 110', 'u', ?)", item, org, gerantId);
        String path = "/api/site-requests/answers", ask = "{\"projectId\":\"" + site + "\",\"itemId\":\"" + item + "\",\"quantity\":6}";
        assertThat(JsonPath.<List<String>>read(ok(post(office, path, ask)), "$[?(@.code == 'TWIN')].text")).isEmpty();
        ok(form(lead, "/api/site-requests", "request", "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + site + "\",\"kind\":\"MATERIAL\",\"itemId\":\"" + item + "\",\"quantity\":6}", "files", List.of()));
        assertThat(JsonPath.<List<String>>read(ok(post(office, path, ask)), "$[?(@.code == 'TWIN')].text")).singleElement().asString().startsWith("Déjà demandé sur ce chantier le ").endsWith("6 u, pas encore servi.");
        assertThat(ok(post(gerant, path, ask))).contains("Déjà demandé par " + name(leadId));
    }

    // ── EV-8: the number ──

    @Test
    void theNumber_isSeenByWhoListens_andNowhereElse() {
        String m = call("\"partyId\":\"" + sub + "\",\"senderName\":\"Le chef\"", "6 coudes"), later = call("\"partyId\":\"" + sub + "\",\"senderName\":\"LE CHEF\"", "7 coudes");
        ok(phone(office, m, PHONE));
        assertThat(text(ok(get(foreman, PATH + "/" + later + "/help")), "$.phone")).isEqualTo("21620123456");
        for (String path : List.of(PATH, PATH + "/" + m, PATH + "/start", "/api/history/SITE_MESSAGE?id=" + m)) assertThat(ok(get(office, path))).as(path).doesNotContain("20123456");
        assertThat(jdbc.queryForObject("select count(*) from event_log where org_id = ? and event_log::text like '%20123456%'", Integer.class, org)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from change_log where org_id = ? and change_log::text like '%20123456%'", Integer.class, org)).isZero();
        for (String path : List.of("/help", "/phone", "/give")) assertThat(("/help".equals(path) ? get(lead, PATH + "/" + m + path) : "/phone".equals(path) ? phone(lead, m, PHONE) : give(lead, m, officeId, "")).statusCode()).as(path).isEqualTo(403);
        refused(get(stranger(), PATH + "/" + m + "/help"), 404, "MESSAGE_NOT_FOUND");
        refused(phone(office, m, "2012"), 400, "PHONE");
        ok(phone(office, m, " "));
        assertThat(jdbc.queryForObject("select count(*) from voice_phone where org_id = ?", Integer.class, org)).isZero();
    }

    @Test
    void theNumber_isReadAsItIsWritten() {
        assertThat(List.of(VoiceHelp.digits("20 123 456"), VoiceHelp.digits("+216 20.123.456"), VoiceHelp.digits("0033 6 12 34 56 78"), VoiceHelp.digits("21620123456")))
                .containsExactly("21620123456", "21620123456", "33612345678", "21620123456");
        for (String wrong : List.of("0612345678", "vingt", "2012345", "+20")) assertThatThrownBy(() -> VoiceHelp.digits(wrong)).as(wrong).isInstanceOf(BadRequestException.class);
    }

    // ── the words of this story ──

    private UUID person(String role) {
        UUID who = user(role, false);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, who);
        return who;
    }

    private UUID userOf(String ignored) { return jdbc.queryForObject("select id from app_user where org_id <> ? order by created_at desc limit 1", UUID.class, org); }

    private HttpResponse<String> receive(String who, String note) { return receive(UUID.randomUUID().toString(), who, note); }

    private HttpResponse<String> receive(String id, String who, String note) {
        return form(office, PATH, "message", "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"source\":\"WHATSAPP\"," + who + ",\"note\":\"" + note + "\"}", "files", List.of());
    }

    private String call(String who, String note) {
        String id = UUID.randomUUID().toString();
        ok(receive(id, who, note));
        return id;
    }

    private HttpResponse<String> give(String who, String m, UUID to, String word) { return post(who, PATH + "/" + m + "/give", "{\"personId\":\"" + to + "\",\"word\":\"" + word + "\"}"); }

    private HttpResponse<String> phone(String who, String m, String number) { return put(who, PATH + "/" + m + "/phone", "{\"phone\":\"" + number + "\"}"); }

    private HttpResponse<String> need(String who, String m, String what) { return need(who, m, what, true); }

    private HttpResponse<String> need(String who, String m, String what, boolean finish) {
        return post(who, PATH + "/" + m + "/needs?finish=" + finish, "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + site + "\",\"kind\":\"OTHER\",\"what\":\"" + what + "\"}");
    }

    private String where(String who, String m) { return text(ok(get(who, PATH + "/" + m)), "$.row.where"); }

    private String name(UUID user) { return jdbc.queryForObject("select full_name from app_user where id = ?", String.class, user); }

    private int events(String m, String action) { return jdbc.queryForObject("select count(*) from event_log where entity_id = ?::uuid and action = ?", Integer.class, m, action); }

    private int waiting(String who) { return JsonPath.<Integer>read(ok(get(who, "/api/my-actions?type=VOICE")), "$.todo"); }
}
