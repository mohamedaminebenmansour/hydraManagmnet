package tn.hydra.voice;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/** T183 (docs/modules/field/dire-telephone.md): « Dire » in the phone app, sent late, twice, or after the office has finished. Invented data only. */
class VoicePhoneTest extends WebCompany {

    private static final String PATH = "/api/voices", ENTRIES = "/api/mobile/entries";

    private UUID chefId, officeId, sub;
    private String office, phone;

    @BeforeEach
    void people() {
        chefId = person("CHEF_CHANTIER");
        jdbc.update("update project_member set can_upload = true where user_id = ?", chefId);
        officeId = person("BUREAU");
        office = signIn(officeId);
        phone = phoneOf(chefId);
        sub = party("SUB", "ST-A");
        jdbc.update("insert into sub_contract (org_id, reference, title, project_id, party_id, signed_on, supply_rule, created_by) values (?, 'CT-1', 'Pose', ?, ?, current_date, 'ASK', ?)", org, site, sub, gerantId);
    }

    /** « Done » of the step: twenty said without network, then the network, and everything arrives twice at the same moment. */
    @Test
    void twentyMessages_sentTwiceAtTheSameMoment_areTwenty_once() {
        List<UUID> ids = IntStream.range(0, 20).mapToObj(i -> UUID.randomUUID()).toList();
        String body = "{\"sentAt\":\"" + Instant.now() + "\",\"entries\":[" + ids.stream().map(i -> said(i, voice(i.toString()), "")).collect(Collectors.joining(",")) + "]}";
        List<CompletableFuture<String>> all = IntStream.range(0, 3).mapToObj(i -> CompletableFuture.supplyAsync(() -> ok(app(phone, "POST", ENTRIES, body)))).toList();
        List<String> states = all.stream().map(CompletableFuture::join).flatMap(r -> JsonPath.<List<String>>read(r, "$.results[*].state").stream()).toList();
        assertThat(states).hasSize(60).containsOnly("created", "duplicate");
        assertThat(states.stream().filter("created"::equals)).hasSize(20);
        String page = ok(get(office, PATH + "?size=200"));
        assertThat(num(page, "$.total")).isEqualByComparingTo("20");
        assertThat(JsonPath.<List<Boolean>>read(page, "$.items[*].coming")).containsOnly(true);
        assertThat(text(page, "$.items[0].where")).startsWith("La voix est encore sur le téléphone de ").endsWith(". Elle arrivera seule.");
        for (UUID i : ids) {
            UUID media = UUID.randomUUID();
            assertThat(file(phone, media, i, "VOICE", voice(i.toString())).statusCode()).isEqualTo(201);
            assertThat(file(phone, media, i, "VOICE", voice(i.toString())).statusCode()).as("sent twice").isEqualTo(200);
        }
        page = ok(get(office, PATH + "?size=200"));
        assertThat(JsonPath.<List<Boolean>>read(page, "$.items[*].coming")).containsOnly(false);
        assertThat(JsonPath.<List<Integer>>read(page, "$.items[*].sounds")).hasSize(20).containsOnly(1);
        assertThat(text(page, "$.items[0].where")).isEqualTo("Envoyé, pas encore écouté.");
    }

    /** DT-6: two people received the same voice on WhatsApp and share it, one before the sound of the other has arrived; the office adds it too. */
    @Test
    void theSameWhatsApp_fromTwoPhonesAndTheOffice_isOneMessage() {
        byte[] ogg = "OggS le même".getBytes(StandardCharsets.UTF_8);
        String second = phoneOf(carrier());
        UUID a = UUID.randomUUID(), b = UUID.randomUUID();
        created(app(phone, "POST", ENTRIES, batch(shared(a, ogg, "{\"partyId\":\"" + sub + "\",\"name\":\"Le chef\"}", ""))));
        created(app(second, "POST", ENTRIES, batch(shared(b, ogg, "{\"name\":\"Un voisin\"}", ",\"note\":\"C'est urgent\""))));
        // The first phone has no battery any more: the sound comes from the second one.
        assertThat(file(second, UUID.randomUUID(), b, "VOICE", ogg).statusCode()).isEqualTo(201);
        assertThat(file(phone, UUID.randomUUID(), a, "VOICE", ogg).statusCode()).as("already here").isEqualTo(200);
        String again = ok(form(office, PATH, "message", "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + site + "\",\"source\":\"WHATSAPP\",\"senderName\":\"X Y\"}", "files", List.of(new Sent("PTT-20260120-WA0003.opus", "audio/ogg", ogg))));
        assertThat(text(again, "$.id")).isEqualTo(a.toString());
        String page = ok(get(office, PATH));
        assertThat(num(page, "$.total")).isEqualByComparingTo("1");
        assertThat(List.of(text(page, "$.items[0].sender"), text(page, "$.items[0].source"), text(page, "$.items[0].saidHow"), text(page, "$.items[0].note"))).containsExactly("Le chef (ST-A)", "WHATSAPP", "FILE", "C'est urgent");
        assertThat(num(page, "$.items[0].sounds")).isEqualByComparingTo("1");
        assertThat(JsonPath.<Boolean>read(page, "$.items[0].coming")).isFalse();
    }

    /** VM-7 from the phone: heard, asked, answered by voice, became. The answer of the office is heard on the phone, by nobody else. */
    @Test
    void theQuestionOfTheOffice_isHeardAndAnsweredOnThePhone() {
        UUID m = send("a");
        assertThat(heard(m)).isFalse();
        ok(post(office, PATH + "/" + m + "/take", "{}"));
        assertThat(heard(m)).isTrue();
        ok(form(office, PATH + "/" + m + "/ask", "words", "{\"text\":\"Quel diamètre ?\"}", "files", List.of(new Sent("q.m4a", "audio/mp4", voice("q")))));
        String question = text(mine(m), "$.message.asked.voice");
        assertThat(text(mine(m), "$.message.asked.words")).isEqualTo("Quel diamètre ?");
        assertThat(app(phone, "GET", "/api/mobile/answers/" + question + "/voice", null).body()).contains("ftypM4A q");
        refused(app(phoneOf(carrier()), "GET", "/api/mobile/answers/" + question + "/voice", null), 404, "VOICE_NOT_FOUND");

        UUID r = UUID.randomUUID();
        refusedEntry(phoneOf(carrier()), reply(UUID.randomUUID(), m, voice("x")), "NOT_YOURS");
        refusedEntry(phone, reply(UUID.randomUUID(), UUID.randomUUID(), voice("x")), "MESSAGE_NOT_FOUND");
        created(app(phone, "POST", ENTRIES, batch(reply(r, m, voice("r")))));
        created200(phone, r, voice("r"));
        assertThat(text(ok(get(office, PATH + "/" + m)), "$.row.state")).isEqualTo("OPEN");
        assertThat(JsonPath.<List<String>>read(ok(get(office, PATH + "/" + m)), "$.parts[*].way")).containsExactly("IN", "ASK", "ASK", "IN");
        assertThat(JsonPath.<Object>read(mine(m), "$.message.asked")).isNull();
        ok(post(office, PATH + "/" + m + "/needs", "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + site + "\",\"kind\":\"OTHER\",\"what\":\"6 coudes\"}"));
        assertThat(List.of(text(mine(m), "$.state"), text(mine(m), "$.message.became[0].title"))).containsExactly("ACCEPTED", "6 coudes");
    }

    /** DT-3, DT-8: the phone was in a trench; the office closed the message meanwhile. What he said is not put away without being heard. */
    @Test
    void whatArrivesAfterTheEnd_opensTheMessageAgain() {
        UUID m = send("a");
        ok(form(office, PATH + "/" + m + "/ask", "words", "{\"text\":\"Quel diamètre ?\"}", "files", List.of()));
        ok(post(office, PATH + "/" + m + "/close", "{\"text\":\"Vu au téléphone\"}"));
        assertThat(List.of(text(mine(m), "$.state"), text(mine(m), "$.reason"))).containsExactly("REFUSED", "Vu au téléphone");
        UUID r = UUID.randomUUID();
        created(app(phone, "POST", ENTRIES, batch(reply(r, m, voice("r")))));
        assertThat(text(mine(m), "$.state")).as("only the sound wakes it").isEqualTo("REFUSED");
        created200(phone, r, voice("r"));
        String d = ok(get(office, PATH + "/" + m));
        assertThat(text(d, "$.row.state")).isEqualTo("OPEN");
        assertThat(JsonPath.<Object>read(d, "$.may.holder")).as("anybody who listens may take it").isNull();
    }

    @Test
    void whatCannotBe_isRefused_andSaid() {
        byte[] v = voice("v");
        UUID used = send("used");
        refusedEntry(phone, said(UUID.randomUUID(), v, "").replace(site.toString(), otherSite.toString()), "PROJECT_NOT_FOUND");
        refusedEntry(phone, said(UUID.randomUUID(), v, "").replace("\"projectId\":\"" + site + "\",", ""), "PROJECT_REQUIRED");
        refusedEntry(phone, "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + site + "\",\"kind\":\"MESSAGE\"}", "MESSAGE_EMPTY");
        refusedEntry(phone, shared(UUID.randomUUID(), v, "{}", ""), "SENDER_REQUIRED");
        refusedEntry(phone, said(UUID.randomUUID(), v, ",\"category\":\"DANCE\""), "KIND_UNKNOWN");
        refusedEntry(phone, said(UUID.randomUUID(), v, "").replace(print(v), "abc"), "MEDIA_DAMAGED");
        refusedEntry(phoneOf(carrier()), said(used, v, ""), "ENTRY_ID_USED");
        refusedEntry(phone, said(ofAnotherCompany(), v, ""), "ENTRY_ID_USED");
        UUID m = UUID.randomUUID(), theirs = UUID.randomUUID();
        created(app(phone, "POST", ENTRIES, batch(said(m, v, ""))));
        byte[] big = new byte[2 * 1024 * 1024 + 1], film = "RIFFxxxxAVI ".getBytes(StandardCharsets.UTF_8);
        System.arraycopy(v, 0, big, 0, v.length);
        refused(file(phone, theirs, m, "VOICE", big), 400, "VOICE_TOO_LONG");
        refused(file(phone, theirs, m, "VOICE", film), 400, "MEDIA_TYPE");
        refused(file(phoneOf(carrier()), theirs, m, "VOICE", v), 404, "ENTRY_NOT_FOUND");
        created200(phone, m, v);
        refused(file(phone, UUID.randomUUID(), m, "VOICE", voice("more")), 409, "TOO_MANY_PHOTOS");
    }

    /** DT-4: « dit le » is never in the future, and the listener is told that the hour is not sure. */
    @Test
    void aWrongClock_isShown() {
        UUID m = UUID.randomUUID();
        Instant wrong = Instant.now().plusSeconds(7200);
        ok(app(phone, "POST", ENTRIES, "{\"sentAt\":\"" + wrong + "\",\"entries\":[" + said(m, voice("c"), ",\"capturedAt\":\"" + wrong + "\",\"category\":\"DANGER\"") + "]}"));
        String row = ok(get(office, PATH + "/" + m));
        assertThat(JsonPath.<Boolean>read(row, "$.row.clock")).isTrue();
        assertThat(JsonPath.<Boolean>read(row, "$.row.urgent")).isTrue();
        assertThat(Instant.parse(text(row, "$.row.saidAt"))).isBeforeOrEqualTo(Instant.now());
    }

    /** DT-7: who may have spoken, known without network. */
    @Test
    void thePhone_knowsWhoSpeaksOnItsChantier() {
        ok(form(office, PATH, "message", "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + site + "\",\"source\":\"CALL\",\"partyId\":\"" + sub + "\",\"senderName\":\"Le chef\",\"note\":\"x\"}", "files", List.of()));
        ok(form(office, PATH, "message", "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + site + "\",\"source\":\"CALL\",\"senderId\":\"" + chefId + "\",\"note\":\"x\"}", "files", List.of()));
        String s = ok(app(phone, "GET", "/api/mobile/start", null));
        assertThat(JsonPath.<List<String>>read(s, "$.sites[0].speakers[?(@.partyId == '" + sub + "')].name")).containsExactly("ST-A", "Le chef");
        assertThat(JsonPath.<List<String>>read(s, "$.sites[0].speakers[?(@.company == 'ST-A')].name")).containsExactly("Le chef");
        assertThat(JsonPath.<List<String>>read(s, "$.sites[0].speakers[*].userId")).contains(officeId.toString()).doesNotContain(chefId.toString());
        UUID m = UUID.randomUUID();
        created(app(phone, "POST", ENTRIES, batch(shared(m, voice("s"), "{\"userId\":\"" + officeId + "\"}", ""))));
        assertThat(JsonPath.<List<String>>read(ok(app(phone, "GET", ENTRIES, null)), "$.items[*].partyName")).as("what I shared, and what I said").hasSize(2);
    }

    // ── What the phone sends ──

    private UUID ofAnotherCompany() {
        UUID m = UUID.randomUUID(), theirs = jdbc.queryForObject("insert into organization (name) values ('Voisin') returning id", UUID.class), who = UUID.randomUUID();
        jdbc.update("insert into app_user (id, org_id, email, password_hash, full_name, is_active) values (?, ?, ?, 'x', 'Voisin', true)", who, theirs, who + "@voisin.test");
        UUID there = jdbc.queryForObject("insert into project (org_id, name, created_by) values (?, 'Voisin', ?) returning id", UUID.class, theirs, who);
        jdbc.update("insert into site_message (id, org_id, project_id, source, sender_id, said_at, said_how, added_by) values (?, ?, ?, 'SAID', ?, now(), 'PHONE', ?)", m, theirs, there, who, who);
        return m;
    }

    private UUID person(String role) {
        UUID who = user(role, false);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, who);
        return who;
    }

    private UUID carrier() {
        UUID who = person("CHEF_CHANTIER");
        jdbc.update("update project_member set can_upload = true where user_id = ?", who);
        return who;
    }

    private String phoneOf(UUID who) { return text(ok(app(null, "POST", "/api/mobile/sign-in", "{\"email\":\"" + who + "@hydra.test\",\"password\":\"" + secret + "\"}")), "$.token"); }

    private UUID send(String mark) {
        UUID m = UUID.randomUUID();
        created(app(phone, "POST", ENTRIES, batch(said(m, voice(mark), ""))));
        created200(phone, m, voice(mark));
        return m;
    }

    private String said(UUID id, byte[] sound, String more) {
        return "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"kind\":\"MESSAGE\",\"source\":\"SAID\",\"files\":1,\"prints\":[\"" + print(sound) + "\"]" + more + "}";
    }

    private String shared(UUID id, byte[] sound, String speaker, String more) { return said(id, sound, ",\"saidFrom\":\"FILE\",\"speaker\":" + speaker + more).replace("\"SAID\"", "\"WHATSAPP\""); }

    private String reply(UUID id, UUID to, byte[] sound) { return said(id, sound, ",\"repliesTo\":\"" + to + "\""); }

    private static String batch(String... entries) { return "{\"entries\":[" + String.join(",", entries) + "]}"; }

    private static void created(HttpResponse<String> r) { assertThat(JsonPath.<List<String>>read(ok(r), "$.results[*].state")).as(r.body()).containsOnly("created"); }

    private void created200(String who, UUID entry, byte[] sound) { assertThat(file(who, UUID.randomUUID(), entry, "VOICE", sound).statusCode()).isEqualTo(201); }

    private void refusedEntry(String who, String entry, String code) {
        String r = ok(app(who, "POST", ENTRIES, batch(entry)));
        assertThat(List.of(text(r, "$.results[0].state"), String.valueOf(text(r, "$.results[0].code")))).as(r).containsExactly("rejected", code);
    }

    private String mine(UUID m) { return JsonPath.parse(JsonPath.<List<Object>>read(ok(app(phone, "GET", ENTRIES, null)), "$.items[?(@.id == '" + m + "')]").getFirst()).jsonString(); }

    private boolean heard(UUID m) { return JsonPath.<Boolean>read(mine(m), "$.message.heard"); }

    private static byte[] voice(String mark) { return ("\0\0\0\u0018ftypM4A " + mark).getBytes(StandardCharsets.ISO_8859_1); }

    private static String print(byte[] b) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(b)); } catch (Exception e) { throw new IllegalStateException(e); }
    }

    private HttpResponse<String> app(String token, String method, String path, String body) {
        HttpRequest.Builder r = HttpRequest.newBuilder(uri(path)).header("Content-Type", "application/json");
        if (token != null) r.header("Authorization", "Bearer " + token);
        return send(r.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(body)));
    }

    private HttpResponse<String> file(String token, UUID id, UUID entry, String kind, byte[] content) {
        return send(HttpRequest.newBuilder(uri("/api/mobile/media/" + id + "?entryId=" + entry + "&kind=" + kind + "&sha256=" + print(content))).header("Content-Type", "application/octet-stream")
                .header("Authorization", "Bearer " + token).PUT(HttpRequest.BodyPublishers.ofByteArray(content)));
    }
}
