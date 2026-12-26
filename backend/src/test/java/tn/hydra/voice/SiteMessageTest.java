package tn.hydra.voice;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/** T176 (docs/modules/field/a-ecouter.md): a voice from the site, until what it became. Invented data only: the « sounds » are a real header and noise. */
class SiteMessageTest extends WebCompany {

    private static final String PATH = "/api/voices";

    private String lead, foreman, office;
    private UUID leadId, foremanId, officeId, sub;

    @BeforeEach
    void people() {
        leadId = person("TEAM_LEAD", site);
        lead = signIn(leadId);
        foremanId = person("CHEF_CHANTIER", site);
        foreman = signIn(foremanId);
        officeId = person("BUREAU", site);
        office = signIn(officeId);
        sub = party("SUB", "ST-A");
        contract(site, sub);
    }

    // ── VM-1 to VM-5: from a voice to records ──

    @Test
    void aVoiceAlone_changesNothing_andHasAnOwner() {
        String m = say(lead, ogg("a"));
        for (String table : List.of("site_request", "ticket", "stock_move", "money_request", "purchase_order")) {
            assertThat(jdbc.queryForObject("select count(*) from " + table + " where org_id = ?", Integer.class, org)).as(table).isZero();
        }
        assertThat(where(lead, m)).isEqualTo("Envoyé, pas encore écouté.");
        assertThat(waiting(foreman, "VOICE")).isEqualTo(1);
        assertThat(waiting(office, "VOICE")).isEqualTo(1);
        assertThat(waiting(lead, "VOICE")).isZero();
        assertThat(num(ok(get(gerant, "/api/blockers")), "$.nobody")).isEqualByComparingTo("0");
    }

    @Test
    void oneVoice_becomesARequestAndAProblem_andTheSenderSeesIt() {
        String m = say(lead, ogg("a"));
        ok(post(office, PATH + "/" + m + "/take", "{}"));
        assertThat(where(lead, m)).isEqualTo("Écouté par " + name(officeId) + ".");
        String r = UUID.randomUUID().toString();
        ok(need(office, m, r, "3 vannes", false));
        ok(need(office, m, r, "3 vannes", false));                                       // the network sent it twice
        assertThat(state(lead, m)).isEqualTo("OPEN");
        String t = UUID.randomUUID().toString(), problem = "{\"id\":\"" + t + "\",\"category\":\"PANNE_ENGIN\",\"title\":\"la pompe\",\"blocking\":true}";
        ok(post(office, PATH + "/" + m + "/problems?finish=true", problem));
        ok(post(office, PATH + "/" + m + "/problems?finish=true", problem));
        assertThat(where(lead, m)).isEqualTo("Devenu : 3 vannes ; Panne d'engin : la pompe.");
        assertThat(jdbc.queryForObject("select count(*) from site_request where org_id = ?", Integer.class, org)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select priority from ticket where id = ?::uuid", String.class, t)).isEqualTo("HIGH");
        assertThat(waiting(office, "VOICE")).isZero();
        // The request has the same circuit as a typed one, and says who spoke.
        assertThat(jdbc.queryForObject("select status from site_request where id = ?::uuid", String.class, r)).isEqualTo("PENDING");
        assertThat(text(ok(get(foreman, PATH + "/of/" + r)), "$[0].sender")).isEqualTo(name(leadId));
        ok(get(lead, "/api/history/SITE_MESSAGE?id=" + m));
        refused(need(office, m, UUID.randomUUID().toString(), "Encore", true), 409, "MESSAGE_ENDED");
    }

    /** VO-16: 100 typed for 10, « C'est tout » pressed too early: the same voice gives the good request. */
    @Test
    void finishedTooEarly_isReopened_andWritten() {
        String m = say(lead, ogg("a")), wrong = UUID.randomUUID().toString();
        ok(need(office, m, wrong, "100 vannes", true));
        ok(post(office, "/api/site-requests/" + wrong + "/cancel", "{}"));
        assertThat(where(lead, m)).isEqualTo("La demande a été retirée.");
        assertThat(post(lead, PATH + "/" + m + "/reopen", "{}").statusCode()).isEqualTo(403);
        ok(post(office, PATH + "/" + m + "/reopen", "{}"));
        ok(post(office, PATH + "/" + m + "/reopen", "{}"));              // pressed twice
        assertThat(waiting(office, "VOICE")).isEqualTo(1);
        ok(need(office, m, UUID.randomUUID().toString(), "10 vannes", true));
        assertThat(where(lead, m)).isEqualTo("Devenu : 10 vannes.");
        assertThat(jdbc.queryForObject("select count(*) from event_log where entity_id = ?::uuid and action = 'VOICE_REOPENED'", Integer.class, m)).isEqualTo(1);
    }

    @Test
    void aRefusedRequest_leavesNoLink() {
        String m = say(lead, ogg("a"));
        refused(need(office, m, UUID.randomUUID().toString(), "x", true), 400, "WHAT_REQUIRED");
        refused(post(office, PATH + "/" + m + "/finish", "{}"), 409, "NOTHING_MADE");
        assertThat(jdbc.queryForObject("select count(*) from site_message_link where org_id = ?", Integer.class, org)).isZero();
        assertThat(state(lead, m)).isEqualTo("OPEN");
        // Another chantier than the one of the message, or money: not from here.
        refused(post(office, PATH + "/" + m + "/needs", "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + otherSite + "\",\"kind\":\"OTHER\",\"what\":\"Une cabane\"}"), 400, "OTHER_SITE");
        refused(post(office, PATH + "/" + m + "/needs", "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + site + "\",\"kind\":\"MONEY\",\"what\":\"Gasoil\"}"), 400, "KIND_UNKNOWN");
    }

    @Test
    void alreadyKnown_joinsTheRecord() {
        String r = UUID.randomUUID().toString();
        ok(form(lead, "/api/site-requests", "request", "{\"id\":\"" + r + "\",\"projectId\":\"" + site + "\",\"kind\":\"OTHER\",\"what\":\"Une cabane\"}", "files", List.of()));
        String m = say(lead, ogg("a"));
        assertThat(JsonPath.<List<String>>read(ok(get(foreman, PATH + "/" + m + "/known")), "$[*].title")).containsExactly("Une cabane");
        refused(post(foreman, PATH + "/" + m + "/join", "{\"id\":\"" + UUID.randomUUID() + "\"}"), 400, "RECORD_UNKNOWN");
        ok(post(foreman, PATH + "/" + m + "/join", "{\"id\":\"" + r + "\"}"));
        assertThat(where(lead, m)).isEqualTo("Devenu : Une cabane.");
        assertThat(jdbc.queryForObject("select count(*) from site_request where org_id = ?", Integer.class, org)).isEqualTo(1);
    }

    // ── VM-6, VM-7: the exchange ──

    @Test
    void notUnderstood_theSenderAnswersOnTheSameMessage() {
        String m = say(lead, ogg("a"));
        ok(words(office, m, "ask", "Quel diamètre ?"));
        assertThat(waiting(office, "VOICE")).isZero();
        assertThat(waiting(lead, "VOICE_REPLY")).isEqualTo(1);
        refused(words(lead, m, "reply", " "), 400, "MESSAGE_EMPTY");
        ok(form(lead, PATH + "/" + m + "/reply", "words", "{}", "files", List.of(ogg("b"))));
        assertThat(waiting(lead, "VOICE_REPLY")).isZero();
        assertThat(waiting(office, "VOICE")).isEqualTo(1);
        refused(words(lead, m, "reply", "Encore"), 409, "NOTHING_ASKED");
        ok(words(office, m, "answer", "C'est compris, demain matin"));
        assertThat(where(lead, m)).isEqualTo("Répondu par " + name(officeId) + ".");
        assertThat(JsonPath.<List<String>>read(ok(get(lead, PATH + "/" + m)), "$.parts[*].way")).containsExactly("IN", "ASK", "IN", "ANSWER");
    }

    @Test
    void aWhatsAppMessage_theOfficeAddsTheAnswer() {
        String m = add(office, "\"partyId\":\"" + sub + "\"", ogg("a"));
        ok(words(office, m, "ask", "Combien ?"));
        assertThat(waiting(office, "VOICE")).isEqualTo(1);                                // nobody else can answer in HYDRA
        ok(form(foreman, PATH + "/" + m + "/reply", "words", "{\"text\":\"Il dit 6\"}", "files", List.of()));
        assertThat(state(office, m)).isEqualTo("OPEN");
    }

    @Test
    void closing_needsAReason() {
        String m = say(lead, ogg("a"));
        refused(post(office, PATH + "/" + m + "/close", "{\"text\":\" \"}"), 400, "REASON_REQUIRED");
        ok(post(office, PATH + "/" + m + "/close", "{\"text\":\"Message envoyé par erreur\"}"));
        assertThat(where(lead, m)).isEqualTo("Fermé par " + name(officeId) + " : Message envoyé par erreur");
    }

    // ── VM-2: one owner ──

    @Test
    void twoListenersAtTheSameMoment_oneHasIt() {
        String m = say(lead, ogg("a"));
        List<Integer> codes = Stream.of(office, foreman).map(p -> CompletableFuture.supplyAsync(() -> post(p, PATH + "/" + m + "/take", "{}").statusCode())).toList().stream()
                .map(CompletableFuture::join).sorted().toList();
        assertThat(codes).containsExactly(204, 409);
        UUID holder = jdbc.queryForObject("select held_by from site_message where id = ?::uuid", UUID.class, m);
        String second = holder.equals(officeId) ? foreman : office;
        assertThat(waiting(second, "VOICE")).isZero();
        refused(need(second, m, UUID.randomUUID().toString(), "3 vannes", true), 409, "MESSAGE_HELD");
        assertThat(text(ok(get(second, PATH + "/" + m)), "$.may.holder")).isEqualTo(name(holder));
        ok(post(second, PATH + "/" + m + "/take?instead=true", "{}"));
        ok(need(second, m, UUID.randomUUID().toString(), "3 vannes", true));
    }

    @Test
    void theNamedListener_thenTheOthersWhenAway_thenTheGerant() {
        String chef = member("CHEF_PROJET", site);
        ok(put(gerant, PATH + "/settings", "{\"listenerId\":\"" + officeId + "\",\"urgentHours\":2,\"usualHours\":8}"));
        String m = say(lead, ogg("a"));
        assertThat(List.of(waiting(office, "VOICE"), waiting(foreman, "VOICE"))).containsExactly(1, 0);
        ok(put(chef, PATH + "/settings/" + site, "{\"listenerId\":\"" + foremanId + "\"}"));
        assertThat(List.of(waiting(office, "VOICE"), waiting(foreman, "VOICE"))).containsExactly(0, 1);
        jdbc.update("update app_user set absent_until = current_date + 3 where id = ?", foremanId);
        assertThat(waiting(office, "VOICE")).isEqualTo(1);
        jdbc.update("update app_user set absent_until = current_date + 3 where id = ?", officeId);
        assertThat(waiting(chef, "VOICE")).isEqualTo(1);
        jdbc.update("update app_user set is_active = false where org_id = ? and not is_owner and id <> ?", org, leadId);
        assertThat(waiting(gerant, "VOICE")).isEqualTo(1);
        assertThat(where(lead, m)).isEqualTo("Envoyé, pas encore écouté.");
        refused(put(gerant, PATH + "/settings", "{\"listenerId\":\"" + leadId + "\"}"), 400, "LISTENER_UNKNOWN");
        refused(put(gerant, PATH + "/settings", "{\"urgentHours\":10,\"usualHours\":2}"), 400, "HOURS");
    }

    @Test
    void late_afterTheTimeOfTheCompany_andDangerComesFirst() {
        String usual = say(lead, ogg("a")), urgent = say(lead, "\"urgent\":true", ogg("b")), danger = say(lead, "\"kind\":\"DANGER\"", ogg("c"));
        assertThat(JsonPath.<List<String>>read(ok(get(office, PATH)), "$.items[*].id")).containsExactly(danger, urgent, usual);
        assertThat(num(ok(get(office, PATH)), "$.late")).isEqualByComparingTo("0");
        jdbc.update("update site_message set waits_since = now() - interval '5 hours' where org_id = ?", org);
        assertThat(num(ok(get(office, PATH + "?state=LATE")), "$.total")).isEqualByComparingTo("2");
        ok(put(gerant, PATH + "/settings", "{\"urgentHours\":2,\"usualHours\":3}"));
        assertThat(num(ok(get(office, PATH + "?state=LATE")), "$.total")).isEqualByComparingTo("3");
    }

    // ── VM-8, VM-12: how it arrives ──

    @Test
    void theSameSoundTwice_isOneMessage_onOneChantier() {
        String m = say(lead, ogg("a"));
        String again = ok(send(office, message(UUID.randomUUID().toString(), "WHATSAPP", ",\"partyId\":\"" + sub + "\""), ogg("a")));
        assertThat(JsonPath.<Boolean>read(again, "$.already")).isTrue();
        assertThat(text(again, "$.id")).isEqualTo(m);
        String id = UUID.randomUUID().toString();
        ok(send(lead, message(id, "SAID", ""), ogg("z")));
        ok(send(lead, message(id, "SAID", ""), ogg("z")));
        assertThat(num(ok(get(office, PATH)), "$.total")).isEqualByComparingTo("2");
        // Together with something new, it is a new message.
        assertThat(JsonPath.<Boolean>read(ok(send(office, message(UUID.randomUUID().toString(), "WHATSAPP", ",\"partyId\":\"" + sub + "\""), ogg("a"), ogg("n"))), "$.already")).isFalse();
    }

    @Test
    void aSoundIsKnownByItsBytes_notByItsName() {
        for (Sent f : List.of(new Sent("PTT-20300101-WA0001.opus", "application/octet-stream", ogg("1").content()), new Sent("voix.txt", "text/plain", sound(new byte[] {0, 0, 0, 28, 'f', 't', 'y', 'p', 'M', '4', 'A', ' '}, "2")),
                new Sent("x", "audio/webm", sound(new byte[] {0x1A, 0x45, (byte) 0xDF, (byte) 0xA3}, "3")))) {
            String m = say(lead, f);
            assertThat(text(ok(get(office, PATH + "/" + m)), "$.parts[0].type")).startsWith("audio/");
        }
        refused(send(lead, message(UUID.randomUUID().toString(), "SAID", ""), new Sent("voix.ogg", "audio/ogg", "<html><script>".getBytes(StandardCharsets.UTF_8))), 400, "VOICE_TYPE");
        refused(send(lead, message(UUID.randomUUID().toString(), "SAID", "")), 400, "MESSAGE_EMPTY");
        String photo = say(lead, new Sent("p.png", "image/png", PHOTO), ogg("4"));
        String parts = ok(get(office, PATH + "/" + photo));
        assertThat(JsonPath.<List<String>>read(parts, "$.parts[*].type")).containsExactly("photo", "audio/ogg");
        for (int i = 0; i < 2; i++) ok(get(office, PATH + "/" + photo + "/parts/" + text(parts, "$.parts[" + i + "].id")));
    }

    @Test
    void aCall_andWhoSpoke() {
        refused(send(office, message(UUID.randomUUID().toString(), "CALL", ",\"note\":\"Il manque 6 coudes\"")), 400, "SENDER_REQUIRED");
        refused(send(office, message(UUID.randomUUID().toString(), "CALL", ",\"senderName\":\"Un voisin\"")), 400, "MESSAGE_EMPTY");
        refused(send(office, message(UUID.randomUUID().toString(), "CALL", ",\"partyId\":\"" + party("SUB", "ST-B") + "\",\"note\":\"Il manque 6 coudes\"")), 400, "TEAM_UNKNOWN");
        String m = UUID.randomUUID().toString();
        ok(send(office, message(m, "CALL", ",\"senderId\":\"" + leadId + "\",\"note\":\"Il manque 6 coudes\",\"saidAt\":\"2099-01-01T00:00:00Z\"")));
        String row = ok(get(lead, PATH + "/" + m));                                        // he called; he sees what became of his call
        assertThat(text(row, "$.row.note")).isEqualTo("Il manque 6 coudes");
        assertThat(Instant.parse(text(row, "$.row.saidAt"))).isBefore(Instant.now().plusSeconds(1));
        assertThat(text(row, "$.row.addedBy")).isEqualTo(name(officeId));
        assertThat(num(ok(get(office, PATH + "?q=coudes&source=CALL&who=" + leadId + "&projectId=" + site + "&view=todo&kind=NONE&state=WAITING&from=" + today.minusDays(1) + "&to=" + today.plusDays(1))), "$.total"))
                .isEqualByComparingTo("1");
        assertThat(get(office, PATH + "/export?q=coudes").statusCode()).isEqualTo(200);
        String start = ok(get(office, PATH + "/start"));
        assertThat(JsonPath.<List<String>>read(start, "$.senders[?(@.kind == 'PARTY')].projectId")).containsExactly(site.toString());
        assertThat(JsonPath.<List<String>>read(start, "$.senders[?(@.id == '" + leadId + "')].projectId")).containsExactly(site.toString());
    }

    @Test
    void whoListens_correctsTheKindAndTheChantier_beforeAnythingIsMade() {
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", otherSite, officeId);
        String m = say(lead, ogg("a"));
        ok(post(office, PATH + "/" + m + "/correct", "{\"kind\":\"DANGER\"}"));
        assertThat(JsonPath.<Boolean>read(ok(get(lead, PATH + "/" + m)), "$.row.urgent")).isTrue();
        ok(post(office, PATH + "/" + m + "/correct", "{\"projectId\":\"" + otherSite + "\"}"));
        refused(get(foreman, PATH + "/" + m), 404, "MESSAGE_NOT_FOUND");
        ok(post(office, PATH + "/" + m + "/correct", "{\"projectId\":\"" + site + "\"}"));
        ok(need(office, m, UUID.randomUUID().toString(), "3 vannes", false));
        refused(post(office, PATH + "/" + m + "/correct", "{\"projectId\":\"" + otherSite + "\"}"), 409, "ALREADY_MADE");
    }

    // ── VM-10: who hears it ──

    @Test
    void rights() {
        String m = say(lead, ogg("a")), part = text(ok(get(lead, PATH + "/" + m)), "$.parts[0].id");
        String outsider = member("SOUS_TRAITANT", site), elsewhere = member("CHEF_PROJET", otherSite), colleague = member("TEAM_LEAD", site);
        for (String path : List.of(PATH, PATH + "/" + m, PATH + "/start", PATH + "/export", PATH + "/" + m + "/parts/" + part, PATH + "/settings")) assertThat(get(outsider, path).statusCode()).as(path).isEqualTo(403);
        assertThat(send(outsider, message(UUID.randomUUID().toString(), "SAID", ""), ogg("x")).statusCode()).isEqualTo(403);
        for (String other : List.of(elsewhere, colleague, stranger())) {
            refused(get(other, PATH + "/" + m), 404, "MESSAGE_NOT_FOUND");
            refused(get(other, PATH + "/" + m + "/parts/" + part), 404, "MESSAGE_NOT_FOUND");
            assertThat(num(ok(get(other, PATH)), "$.total")).isEqualByComparingTo("0");
            assertThat(JsonPath.<List<Object>>read(ok(get(other, PATH + "/of/" + m)), "$")).isEmpty();
        }
        refused(send(elsewhere, message(UUID.randomUUID().toString(), "SAID", ""), ogg("x")), 404, "PROJECT_NOT_FOUND");
        refused(get(colleague, "/api/history/SITE_MESSAGE?id=" + m), 404, "RECORD_NOT_FOUND");
        refused(post(elsewhere, PATH + "/" + m + "/take", "{}"), 404, "MESSAGE_NOT_FOUND");
        for (String act : List.of("take", "needs", "problems", "join", "finish", "close", "correct")) assertThat(post(lead, PATH + "/" + m + "/" + act, "{}").statusCode()).as(act).isEqualTo(403);
        refused(put(foreman, PATH + "/settings", "{}"), 409, "NOT_YOURS");
        refused(put(foreman, PATH + "/settings/" + site, "{}"), 409, "NOT_YOURS");
        // The part of another message is not opened through mine.
        String mine = say(colleague, ogg("k"));
        refused(get(colleague, PATH + "/" + mine + "/parts/" + part), 404, "VOICE_NOT_FOUND");
    }

    @Test
    void everyOffice_listens_andWhoServesTheRequestHearsIt() {
        for (String role : List.of("BUREAU", "ACHAT", "MAGASIN", "CHEF_PROJET", "CONDUCTEUR", "CHEF_CHANTIER")) assertThat(get(member(role, site), PATH + "/settings").statusCode()).as(role).isEqualTo(200);
        for (String role : List.of("TEAM_LEAD", "MECHANIC", "QA", "COMPTABLE_EXT", "SOUS_TRAITANT")) assertThat(get(member(role, site), PATH + "/settings").statusCode()).as(role).isEqualTo(403);
        // The right is taken from the storekeeper by the company: he hears only what he serves.
        UUID keeperId = person("MAGASIN", site);
        jdbc.update("delete from role_permission where permission_id = 'VOICE_LISTEN' and role_id in (select role_id from user_role where user_id = ?)", keeperId);
        try {
            String keeper = signIn(keeperId), m = say(lead, ogg("a"));
            refused(get(keeper, PATH + "/" + m), 404, "MESSAGE_NOT_FOUND");
            ok(need(office, m, UUID.randomUUID().toString(), "3 vannes", true));
            ok(get(keeper, PATH + "/" + m));
        } finally {
            jdbc.update("insert into role_permission (role_id, permission_id) select role_id, 'VOICE_LISTEN' from user_role where user_id = ? on conflict do nothing", keeperId);
        }
    }

    // ── the words of this story ──

    private UUID person(String role, UUID project) {
        UUID who = user(role, false);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", project, who);
        return who;
    }

    private void contract(UUID project, UUID who) {
        jdbc.update("insert into sub_contract (org_id, reference, title, project_id, party_id, signed_on, supply_rule, created_by) values (?, 'CT-1', 'Pose', ?, ?, current_date, 'ASK', ?)", org, project, who, gerantId);
    }

    private static byte[] sound(byte[] head, String noise) {
        byte[] b = Arrays.copyOf(head, 64);
        byte[] n = noise.getBytes(StandardCharsets.UTF_8);
        System.arraycopy(n, 0, b, 40, n.length);
        return b;
    }

    private static Sent ogg(String noise) { return new Sent("voix.ogg", "audio/ogg", sound(new byte[] {'O', 'g', 'g', 'S', 0, 2}, noise)); }

    private String message(String id, String source, String more) { return "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"source\":\"" + source + "\"" + more + "}"; }

    private HttpResponse<String> send(String who, String message, Sent... files) { return form(who, PATH, "message", message, "files", List.of(files)); }

    private String say(String who, Sent... files) { return say(who, "", files); }

    private String say(String who, String more, Sent... files) {
        String id = UUID.randomUUID().toString();
        ok(send(who, message(id, "SAID", more.isEmpty() ? "" : "," + more), files));
        return id;
    }

    private String add(String who, String sender, Sent... files) {
        String id = UUID.randomUUID().toString();
        ok(send(who, message(id, "WHATSAPP", "," + sender), files));
        return id;
    }

    private HttpResponse<String> need(String who, String m, String r, String what, boolean finish) {
        return post(who, PATH + "/" + m + "/needs?finish=" + finish, "{\"id\":\"" + r + "\",\"projectId\":\"" + site + "\",\"kind\":\"OTHER\",\"what\":\"" + what + "\"}");
    }

    private HttpResponse<String> words(String who, String m, String act, String text) { return form(who, PATH + "/" + m + "/" + act, "words", "{\"text\":\"" + text + "\"}", "files", List.of()); }

    private String state(String who, String m) { return text(ok(get(who, PATH + "/" + m)), "$.row.state"); }

    private String where(String who, String m) { return text(ok(get(who, PATH + "/" + m)), "$.row.where"); }

    private String name(UUID user) { return jdbc.queryForObject("select full_name from app_user where id = ?", String.class, user); }

    private int waiting(String who, String type) { return JsonPath.<Integer>read(ok(get(who, "/api/my-actions?type=" + type)), "$.todo"); }
}
