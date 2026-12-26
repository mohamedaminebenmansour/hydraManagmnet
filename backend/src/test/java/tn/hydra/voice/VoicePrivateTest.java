package tn.hydra.voice;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataAccessException;
import tn.hydra.answer.SoundStore;
import tn.hydra.support.WebCompany;

import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** T186 (docs/modules/field/sons-gardes.md): « Message privé », the move to the files, the delay, who heard. The clock is off: the test says « look ». Invented data only. */
class VoicePrivateTest extends WebCompany {

    private static final String PATH = "/api/voices";

    @Autowired
    private SoundJob job;

    private UUID leadId, officeId, sub;
    private String lead, office;

    @BeforeEach
    void people() {
        leadId = person("TEAM_LEAD");
        lead = signIn(leadId);
        officeId = person("BUREAU");
        office = signIn(officeId);
        sub = party("SUB", "ST-A");
        jdbc.update("insert into sub_contract (org_id, reference, title, project_id, party_id, signed_on, supply_rule, created_by) values (?, 'CT-A', 'Pose', ?, ?, current_date, 'ASK', ?)", org, site, sub, gerantId);
    }

    // ── Where it is ──

    @Test
    void aNewSound_isAFile_andTheDatabaseKeepsItsFingerprint() {
        String m = whatsapp("a"), p = part(m);
        assertThat(jdbc.queryForMap("select content, size_bytes, sha256 from site_message_part where id = ?::uuid", p)).containsEntry("content", null).containsEntry("size_bytes", ogg("a").length)
                .containsEntry("sha256", SoundStore.sha256(ogg("a")));
        assertThat(file(p)).hasBinaryContent(ogg("a"));
        assertThat(ok(get(office, PATH + "/" + m + "/parts/" + p)).getBytes()).isEqualTo(ogg("a"));
        // A refused message leaves no file.
        long before = files();
        refused(form(office, PATH, "message", message("\"partyId\":\"" + sub + "\"").replace(site.toString(), UUID.randomUUID().toString()), "files", List.of(new Sent("a.ogg", "audio/ogg", ogg("refused")))), 404, "PROJECT_NOT_FOUND");
        assertThat(files()).isEqualTo(before);
    }

    /** SK5: before T186 the sounds were in the database. */
    @Test
    void theOldOnes_move_onceEach_alsoWhenTwoServersLookTogether_andTheSameVoiceIsStillKnown() throws Exception {
        String m = whatsapp("a"), p = part(m);
        old(p, ogg("a"));
        CyclicBarrier together = new CyclicBarrier(2);
        try (var two = Executors.newFixedThreadPool(2)) {
            for (int i = 0; i < 2; i++) two.submit(() -> { together.await(5, TimeUnit.SECONDS); job.turn(); return null; });
        }
        assertThat(file(p)).hasBinaryContent(ogg("a"));
        assertThat(jdbc.queryForObject("select count(*) from site_message_part where org_id = ? and content is not null", Integer.class, org)).isZero();
        assertThat(ok(get(office, PATH + "/" + m + "/parts/" + p)).getBytes()).isEqualTo(ogg("a"));
        String again = ok(send("a"));
        assertThat(JsonPath.<Boolean>read(again, "$.already")).isTrue();
        assertThat(text(again, "$.id")).isEqualTo(m);
    }

    @Test
    void whatTheDatabaseRefuses_whateverTheProgramDoes() {
        String p = part(whatsapp("a"));
        for (String wrong : List.of("sha256 = repeat('0', 64)", "content_type = 'audio/mp4'", "storage_key = 'org/ailleurs/voix/x'", "storage_key = null", "hidden_at = now()", "content = '\\x00'")) {
            assertThatThrownBy(() -> jdbc.update("update site_message_part set " + wrong + " where id = ?::uuid", p)).as(wrong).isInstanceOf(DataAccessException.class);
        }
        jdbc.update("update site_message_part set erased_at = now() where id = ?::uuid", p);
        assertThatThrownBy(() -> jdbc.update("update site_message_part set erased_at = null where id = ?::uuid", p)).isInstanceOf(DataAccessException.class);
    }

    @Test
    void aFileChangedOutside_isSaid_notPlayed() throws Exception {
        String m = whatsapp("a"), p = part(m);
        Files.write(file(p), ogg("b"));
        refused(get(office, PATH + "/" + m + "/parts/" + p), 409, "SOUND_UNREADABLE");
    }

    // ── SK1: « Message privé » ──

    @Test
    void aPrivateSound_isRefusedToEverybody_onEveryAddress_andTheLineStays() {
        String m = whatsapp("a"), p = part(m), sound = PATH + "/" + m + "/parts/" + p, need = UUID.randomUUID().toString();
        ok(post(office, PATH + "/" + m + "/needs", "{\"id\":\"" + need + "\",\"projectId\":\"" + site + "\",\"kind\":\"OTHER\",\"what\":\"6 coudes\"}"));
        assertThat(text(ok(get(office, PATH + "/of/" + need)), "$[0].sound")).isEqualTo(p);
        refused(hide(office, m, p, " "), 400, "REASON_REQUIRED");
        assertThat(hide(lead, m, p, "Privé").statusCode()).isEqualTo(403);
        refused(hide(stranger(), m, p, "Privé"), 404, "MESSAGE_NOT_FOUND");
        ok(hide(office, m, p, "Il parle de sa famille"));
        ok(hide(office, m, p, "pressé deux fois"));
        for (String who : List.of(office, gerant)) {
            refused(get(who, sound), 404, "VOICE_NOT_FOUND");
            assertThat(JsonPath.<Object>read(ok(get(who, PATH + "/of/" + need)), "$[0].sound")).isNull();
            assertThat(JsonPath.<Object>read(ok(get(who, PATH + "/" + m)), "$.row.sound")).isNull();
        }
        String d = ok(get(office, PATH + "/" + m));
        assertThat(List.of(text(d, "$.parts[0].hidden.why"), text(d, "$.parts[0].hidden.by"), text(d, "$.row.sounds"))).containsExactly("Il parle de sa famille", name(officeId), "1");
        assertThat(ok(get(gerant, "/api/dossiers/NEED/" + need))).doesNotContain(p);
        assertThat(events(m, "VOICE_HIDDEN")).isEqualTo(1);
        // The same voice added again is still known, and stays hidden.
        assertThat(JsonPath.<Boolean>read(ok(send("a")), "$.already")).isTrue();
        // Only the gérant puts it back.
        refused(post(office, sound + "/show", "{}"), 409, "NOT_YOURS");
        ok(post(gerant, sound + "/show", "{}"));
        assertThat(ok(get(office, sound)).getBytes()).isEqualTo(ogg("a"));
    }

    /** The answer of the office, on the phone of who spoke. */
    @Test
    void aPrivateAnswer_isRefusedOnThePhoneToo() {
        String m = UUID.randomUUID().toString();
        ok(form(lead, PATH, "message", "{\"id\":\"" + m + "\",\"projectId\":\"" + site + "\",\"source\":\"SAID\",\"note\":\"6 coudes\"}", "files", List.of()));
        ok(form(office, PATH + "/" + m + "/ask", "words", "{}", "files", List.of(new Sent("q.ogg", "audio/ogg", ogg("q")))));
        String p = jdbc.queryForObject("select id::text from site_message_part where message_id = ?::uuid and way = 'ASK'", String.class, m), phone = "/api/mobile/answers/" + p + "/voice", token = phoneOf(leadId);
        assertThat(ok(app(token, "GET", phone, null)).getBytes()).isEqualTo(ogg("q"));
        assertThat(ok(app(token, "GET", "/api/mobile/entries", null))).contains(p);
        ok(hide(office, m, p, "Envoyé par erreur"));
        assertThat(app(token, "GET", phone, null).statusCode()).isEqualTo(404);
        assertThat(ok(app(token, "GET", "/api/mobile/entries", null))).doesNotContain(p);
    }

    @Test
    void onlyTheGerantDeletes_hiddenFirst_andTheFileGoes() {
        String m = whatsapp("a"), p = part(m), sound = PATH + "/" + m + "/parts/" + p;
        Path file = file(p);
        refused(post(gerant, sound + "/erase", "{}"), 409, "HIDE_FIRST");
        ok(hide(office, m, p, "Privé"));
        refused(post(office, sound + "/erase", "{}"), 409, "NOT_YOURS");
        ok(post(gerant, sound + "/erase", "{}"));
        ok(post(gerant, sound + "/erase", "{}"));
        refused(post(gerant, sound + "/show", "{}"), 409, "SOUND_ERASED");
        String d = ok(get(office, PATH + "/" + m));
        assertThat(JsonPath.<Boolean>read(d, "$.parts[0].hidden.erased")).isTrue();
        assertThat(text(d, "$.parts[0].hidden.by")).isEqualTo(name(gerantId));
        assertThat(events(m, "VOICE_ERASED")).isEqualTo(1);
        job.turn();
        assertThat(file).exists();                                                 // a backup may be reading it
        later();
        job.turn();
        assertThat(file).doesNotExist();
        assertThat(jdbc.queryForObject("select storage_key from site_message_part where id = ?::uuid", String.class, p)).isNull();
        assertThat(JsonPath.<Boolean>read(ok(send("a")), "$.already")).isTrue();
    }

    // ── SK4 ──

    @Test
    void whoHeard_isWrittenOnceADay_andOnlyTheGerantReadsIt() {
        String m = whatsapp("a"), p = part(m);
        for (int i = 0; i < 3; i++) ok(get(office, PATH + "/" + m + "/parts/" + p));
        assertThat(JsonPath.<List<String>>read(ok(get(gerant, PATH + "/" + m + "/heard")), "$[*].name")).containsExactly(name(officeId));
        refused(get(office, PATH + "/" + m + "/heard"), 409, "NOT_YOURS");
        assertThat(get(lead, PATH + "/" + m + "/heard").statusCode()).isEqualTo(403);
    }

    // ── SK2, SK3 ──

    @Test
    void withoutADelay_nothingIsEverDeleted() {
        String m = finished("a", 200);
        assertThat(JsonPath.<Object>read(ok(get(gerant, PATH + "/keep")), "$.months")).isNull();
        job.turn();
        assertThat(erased(m)).isFalse();
    }

    @Test
    void theDelay_isOfTheGerant_waitsSevenDays_andKeepsWhatIsStillDiscussed() {
        String done = finished("a", 13), young = finished("b", 5), waiting = whatsapp("c"), needOpen = finished("d", 13), problem = finished("e", 13), disputed = finished("f", 13);
        link(needOpen, "NEED", id("insert into site_request (id, org_id, project_id, kind, what, asked_by, captured_at) values (gen_random_uuid(), ?, ?, 'OTHER', 'Coudes', ?, now()) returning id", org, site, leadId));
        UUID ticket = id("insert into ticket (org_id, project_id, type, title, status, created_by) values (?, ?, 'PROBLEME', 'Fuite', 'OPEN', ?) returning id", org, site, officeId);
        link(problem, "PROBLEM", ticket);
        UUID other = party("SUB", "ST-B"), contract = id("insert into sub_contract (org_id, reference, title, project_id, party_id, signed_on, supply_rule, created_by) values (?, 'CT-1', 'Pose', ?, ?, current_date, 'ASK', ?) returning id", org, site, other, gerantId);
        jdbc.update("update site_message set party_id = ? where id = ?::uuid", other, disputed);
        UUID dispute = id("insert into sub_dispute (id, org_id, contract_id, kind, line_text, reason, created_by) values (gen_random_uuid(), ?, ?, 'OTHER', 'Une ligne', 'Pas d''accord', ?) returning id", org, contract, officeId);

        refused(put(office, PATH + "/keep", "{\"months\":12}"), 409, "NOT_YOURS");
        for (String wrong : List.of("0", "121")) refused(put(gerant, PATH + "/keep", "{\"months\":" + wrong + "}"), 400, "MONTHS");
        assertThat(num(ok(get(gerant, PATH + "/keep?months=12")), "$.old")).isEqualByComparingTo("1");
        assertThat(text(ok(put(gerant, PATH + "/keep", "{\"months\":12}")), "$.from")).isEqualTo(today.plusDays(7).toString());
        job.turn();
        assertThat(erased(done)).isFalse();                                        // seven days to change his mind
        jdbc.update("update voice_setting set erase_from = current_date where org_id = ?", org);
        Path file = file(part(done));
        job.turn();
        assertThat(List.of(erased(done), erased(young), erased(waiting), erased(needOpen), erased(problem), erased(disputed))).containsExactly(true, false, false, false, false, false);
        later();
        job.turn();
        assertThat(file).doesNotExist();
        String d = ok(get(office, PATH + "/" + done));
        assertThat(JsonPath.<Object>read(d, "$.parts[0].hidden.by")).isNull();
        assertThat(events(done, "VOICE_ERASED")).isEqualTo(1);
        // Everything is over: they go at the next turn.
        jdbc.update("update ticket set status = 'CLOSED' where id = ?", ticket);
        jdbc.update("update sub_dispute set status = 'KEPT', decided_at = now(), decided_by = ? where id = ?", gerantId, dispute);
        job.turn();
        assertThat(List.of(erased(problem), erased(disputed), erased(needOpen))).containsExactly(true, true, false);
        // « Jamais » again.
        assertThat(JsonPath.<Object>read(ok(put(gerant, PATH + "/keep", "{\"months\":null}")), "$.from")).isNull();
    }

    // ── T197: a sound that cannot move ──

    @Test
    void aSoundThatCannotMove_isTriedThreeTimes_thenOnceADay_theGerantIsToldOnce_andItStillPlays() throws Exception {
        String m = whatsapp("a"), p = part(m), sound = PATH + "/" + m + "/parts/" + p;
        Path place = file(p);
        old(p, ogg("a"));
        Files.delete(place);
        Files.createDirectories(place.resolve("in-the-way"));                      // the disk refuses this file, and only this one
        for (int i = 0; i < 2; i++) job.turn();
        assertThat(told(gerant)).isZero();
        for (int i = 0; i < 3; i++) job.turn();
        assertThat(tries(p)).as("the third one waits a day").isEqualTo(3);
        assertThat(told(gerant)).isEqualTo(1);
        assertThat(told(office)).isZero();
        assertThat(ok(get(office, sound)).getBytes()).isEqualTo(ogg("a"));
        jdbc.update("update site_message_part set move_next = now() - interval '1 minute' where id = ?::uuid", p);
        for (int i = 0; i < 2; i++) job.turn();
        assertThat(tries(p)).as("once a day").isEqualTo(4);
        // « J'ai compris »: the same breakdown never comes back, also with a second sound.
        refused(post(office, PATH + "/keep/stuck-seen", "{}"), 409, "NOT_YOURS");
        assertThat(JsonPath.<Boolean>read(ok(post(gerant, PATH + "/keep/stuck-seen", "{}")), "$.stuck.seen")).isTrue();
        jdbc.update("update site_message_part set move_next = now() - interval '1 minute' where id = ?::uuid", p);
        job.turn();
        assertThat(told(gerant)).isZero();
        // The storage is repaired: it moves, and nothing is left to say.
        Files.delete(place.resolve("in-the-way"));
        Files.delete(place);
        jdbc.update("update site_message_part set move_next = now() - interval '1 minute' where id = ?::uuid", p);
        job.turn();
        assertThat(file(p)).hasBinaryContent(ogg("a"));
        assertThat(num(ok(get(gerant, PATH + "/keep")), "$.stuck.count")).isZero();
        assertThat(ok(get(office, sound)).getBytes()).isEqualTo(ogg("a"));
    }

    // ── the words of this story ──

    private UUID person(String role) {
        UUID who = user(role, false);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, who);
        return who;
    }

    private static byte[] ogg(String what) { return ("OggS" + what.repeat(20)).getBytes(); }

    private String message(String who) { return "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + site + "\",\"source\":\"WHATSAPP\"," + who + "}"; }

    private HttpResponse<String> send(String what) { return form(office, PATH, "message", message("\"partyId\":\"" + sub + "\""), "files", List.of(new Sent("PTT.opus", "audio/ogg", ogg(what)))); }

    private String whatsapp(String what) { return text(ok(send(what)), "$.id"); }

    private String finished(String what, int months) {
        String m = whatsapp(what);
        ok(post(office, PATH + "/" + m + "/close", "{\"text\":\"Déjà fait\"}"));
        jdbc.update("update site_message set ended_at = now() - make_interval(months => ?) where id = ?::uuid", months, m);
        return m;
    }

    private int tries(String part) { return jdbc.queryForObject("select move_tries from site_message_part where id = ?::uuid", Integer.class, part); }

    private int told(String who) {
        List<Integer> n = JsonPath.read(ok(get(who, "/api/home")), "$.lines[?(@.code == 'SOUND_STUCK')].count");
        return n.isEmpty() ? 0 : n.getFirst();
    }

    private void link(String m, String kind, UUID target) {
        jdbc.update("insert into site_message_link (org_id, message_id, kind, target_id, created_by) values (?, ?::uuid, ?, ?, ?)", org, m, kind, target, officeId);
    }

    private String part(String m) { return jdbc.queryForObject("select id::text from site_message_part where message_id = ?::uuid and sha256 is not null", String.class, m); }

    private Path file(String part) { return Path.of("target/test-files", jdbc.queryForObject("select storage_key from site_message_part where id = ?::uuid", String.class, part)); }

    private long files() {
        Path folder = Path.of("target/test-files/org/" + org + "/voix");
        try (var all = Files.list(folder)) { return all.count(); } catch (java.io.IOException e) { return 0; }
    }

    /** As V166 wrote it. */
    private void old(String part, byte[] content) {
        past("update site_message_part set content = ?, storage_key = null, size_bytes = null where id = ?::uuid", content, part);
    }

    private void later() { past("update site_message_part set erased_at = erased_at - interval '3 hours' where org_id = ? and erased_at is not null", org); }

    private void past(String sql, Object... args) {
        jdbc.execute("alter table site_message_part disable trigger sound_guard");
        try { jdbc.update(sql, args); } finally { jdbc.execute("alter table site_message_part enable trigger sound_guard"); }
    }

    private boolean erased(String m) { return jdbc.queryForObject("select erased_at is not null from site_message_part where message_id = ?::uuid and sha256 is not null", Boolean.class, m); }

    private HttpResponse<String> hide(String who, String m, String p, String why) { return post(who, PATH + "/" + m + "/parts/" + p + "/hide", "{\"text\":\"" + why + "\"}"); }

    private String name(UUID user) { return jdbc.queryForObject("select full_name from app_user where id = ?", String.class, user); }

    private int events(String m, String action) { return jdbc.queryForObject("select count(*) from event_log where entity_id = ?::uuid and action = ?", Integer.class, m, action); }
}
