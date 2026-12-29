package tn.hydra.mobile;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import tn.hydra.support.TestCompany;

import java.io.IOException;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.refused;

/**
 * T129 (docs/modules/terrain-mobile.md §0): what the site app sends, through the real server. The examples of
 * contract/mobile/examples are sent as they are: the app reads the same files, so a changed field breaks a test on both sides.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MobileEntriesTest {

    private static final String ENTRIES = "/api/mobile/entries", START = "/api/mobile/start";
    private static final String SITE = "00000000-0000-4000-8000-0000000000a1", ARTICLE = "00000000-0000-4000-8000-0000000000b1", BOX = "00000000-0000-4000-8000-0000000000c1", EXAMPLE = "00000000-0000-4000-8000-0000000000";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private UUID chef;
    private UUID article;
    private UUID box;
    private String token;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        chef = co.member("CHEF_CHANTIER");
        jdbc.update("update project set kind = 'CHANTIER' where id = ?", co.site);
        jdbc.update("update project_member set can_upload = true where user_id = ?", chef);
        UUID version = co.id("insert into bordereau_version (org_id, project_id, version_no, label, status, created_by) values (?, ?, 1, 'V1', 'ACTIVE', ?) returning id", co.org, co.site, co.gerant);
        article = co.id("""
                insert into bordereau_line (org_id, version_id, section_path, article_no, sort_order, designation, unit, quantity, unit_price)
                values (?, ?, array['Lot exemple'], '1.1', 1, 'Tuyau d''essai', 'ML', 500, 10) returning article_id
                """, co.org, version);
        box = co.id("insert into cash_pot (org_id, type, project_id, name, holder_id) values (?, 'PROJECT', ?, 'Caisse Exemple', ?) returning id", co.org, co.site, chef);
        token = co.phone(chef);
    }

    @Test
    void theExamplesAreReceived_andTheAnswersHaveTheShapeOfTheExamples() {
        ok(app("POST", ENTRIES, batch(entry(UUID.randomUUID(), "TEAM", "\"team\":[{\"trade\":\"Maçon\",\"count\":4,\"hours\":8}]"))));
        co.id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, status, label, created_by) values (?, 'IN', 500, 'TND', current_date, ?, 'POSTED', 'Fonds', ?) returning id",
                co.org, box, co.gerant);
        assertThat(shape(ok(app("GET", "/api/mobile/money", null)))).isEqualTo(shape(example("money-response")));
        co.member("BUREAU");
        String start = ok(app("GET", START, null));
        assertThat(shape(start)).isEqualTo(shape(example("start-response")));
        assertThat((String) JsonPath.read(start, "$.sites[0].articles[0].id")).isEqualTo(article.toString());
        assertThat((String) JsonPath.read(start, "$.news.from")).as("T184: the hours of the company").isEqualTo("07:00");
        jdbc.update("insert into notice_setting (org_id, push_on) values (?, false)", co.org);
        assertThat((Object) JsonPath.read(ok(app("GET", START, null)), "$.news")).as("the company wants no notification").isNull();
        assertThat(start).as("no price on site").doesNotContain("rice");

        String prefix = UUID.randomUUID().toString().substring(0, 34);
        String answer = ok(app("POST", ENTRIES, example("entries-request").replace(SITE, co.site.toString()).replace(ARTICLE, article.toString()).replace(BOX, box.toString()).replace(EXAMPLE, prefix)));
        assertThat(shape(answer)).isEqualTo(shape(example("entries-response")));
        assertThat(answer).isEqualTo(oneLine(example("entries-response").replace(EXAMPLE, prefix)));

        // T183: the office asks about one message, makes a request of the other and answers it, so that every field is there.
        byte[] m4a = "\0\0\0\u0018ftypM4A voix".getBytes(StandardCharsets.ISO_8859_1);
        assertThat(co.phoneFile(token, UUID.randomUUID(), UUID.fromString(prefix + "19"), "VOICE", PhoneFile.print(m4a), m4a).statusCode()).isEqualTo(201);
        ok(co.post(co.signIn(co.gerant), "/api/voices/" + prefix + "20/needs?finish=false", "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + co.site + "\",\"kind\":\"OTHER\",\"what\":\"Coude\"}"));
        for (String[] w : new String[][] {{"19", "ASK", "Quel diamètre ?"}, {"20", "ANSWER", "Livré demain à 8 h"}}) {
            jdbc.update("insert into site_message_part (org_id, message_id, position, way, words, created_by) values (?, ?::uuid, 9, ?, ?, ?)", co.org, prefix + w[0], w[1], w[2], co.gerant);
        }
        jdbc.update("update site_message set status = 'ASKED' where id = ?::uuid", prefix + "19");
        jdbc.update("update site_message set status = 'DONE', ended_at = now(), ended_by = ? where id = ?::uuid", co.gerant, prefix + "20");

        String mine = ok(app("GET", ENTRIES, null));
        assertThat(shape(mine)).isEqualTo(shape(example("mine-response")));
        assertThat((List<String>) JsonPath.read(mine, "$.items[*].kind")).containsExactlyInAnyOrder("WORK", "RECEPTION", "CASH", "PAPER", "PROBLEM", "TEAM", "TEAM", "MONEY", "MESSAGE", "MESSAGE");
        assertThat(co.text("select title from ticket where org_id = ? and priority = 'HIGH'", co.org)).isEqualTo("Panne d'engin : La pompe ne démarre plus");
        assertThat(count("site_entry where source = 'mobile' and lat is not null and phone_id is not null and org_id = ?")).isEqualTo(1);
        assertThat(shape(ok(co.phoneSignIn(chef, "")))).isEqualTo(shape(example("sign-in-response")));
    }

    /** T140: the office changes what the rule chose, and takes its choice back. */
    @Test
    void aPictureChosenByTheCompany_replacesTheOneOfTheRule() {
        co.id("insert into site_resource (org_id, kind, name, created_by) values (?, 'PEOPLE', 'Équipe B', ?) returning id", co.org, co.gerant);
        String office = co.signIn(co.gerant), trades = "/api/site-days/resources", picture = "/api/projects/" + co.site + "/articles/" + article + "/picture";
        String start = ok(app("GET", START, null));
        assertThat((String) JsonPath.read(start, "$.sites[0].articles[0].picture")).isEqualTo("layPipe");
        assertThat((String) JsonPath.read(start, "$.tradeLooks[0].picture")).isEqualTo("labour");
        assertThat((String) JsonPath.read(start, "$.tradeLooks[0].ar")).isNull();

        String id = JsonPath.read(ok(co.get(office, trades)), "$[0].id"), body = "{\"name\":\"Équipe B\",\"archived\":false,\"picture\":\"%s\",\"nameAr\":\"فريق ب\",\"nameEn\":\" \"}";
        refused(co.put(office, trades + "/" + id, body.formatted("unicorn")), 400, "PICTURE_UNKNOWN");
        ok(co.put(office, trades + "/" + id, body.formatted("pipeman")));
        refused(co.put(office, picture, "{\"picture\":\"mason\"}"), 400, "PICTURE_UNKNOWN");
        refused(co.put(co.signIn(chef), picture, "{\"picture\":\"valve\"}"), 403, "FORBIDDEN");
        assertThat((String) JsonPath.read(ok(co.put(office, picture, "{\"picture\":\"valve\"}")), "$.byRule")).isEqualTo("layPipe");
        start = ok(app("GET", START, null));
        assertThat((String) JsonPath.read(start, "$.sites[0].articles[0].picture")).isEqualTo("valve");
        assertThat((String) JsonPath.read(start, "$.tradeLooks[0].picture")).isEqualTo("pipeman");
        assertThat((String) JsonPath.read(start, "$.tradeLooks[0].ar")).isEqualTo("فريق ب");
        assertThat((String) JsonPath.read(start, "$.tradeLooks[0].en")).as("an empty box is no name").isNull();

        ok(co.put(office, picture, "{\"picture\":null}"));
        assertThat((String) JsonPath.read(ok(co.get(office, picture)), "$.chosen")).isNull();
        assertThat((String) JsonPath.read(ok(app("GET", START, null)), "$.sites[0].articles[0].picture")).isEqualTo("layPipe");
        refused(co.get(office, "/api/projects/" + co.site + "/articles/" + UUID.randomUUID() + "/picture"), 404, "ARTICLE_NOT_FOUND");
    }

    @Test
    void sentTenTimes_evenAtTheSameMoment_isOneEntry() {
        UUID work = UUID.randomUUID(), problem = UUID.randomUUID();
        String body = batch(entry(work, "WORK", "\"note\":\"R1\""), entry(problem, "PROBLEM", "\"category\":\"METEO\""));
        List<CompletableFuture<String>> all = java.util.stream.IntStream.range(0, 10).mapToObj(i -> CompletableFuture.supplyAsync(() -> ok(app("POST", ENTRIES, body)))).toList();
        List<String> states = all.stream().map(CompletableFuture::join).flatMap(r -> ((List<String>) JsonPath.read(r, "$.results[*].state")).stream()).toList();
        assertThat(states).hasSize(20).containsOnly("created", "duplicate");
        assertThat(states.stream().filter("created"::equals).count()).isEqualTo(2);
        assertThat(count("site_entry where org_id = ?")).isEqualTo(1);
        assertThat(count("ticket where org_id = ?")).isEqualTo(1);
    }

    @Test
    void theFilesFollow_once_checkedByTheirPrint() {
        UUID entry = UUID.randomUUID(), photo = UUID.randomUUID(), voice = UUID.randomUUID();
        byte[] jpeg = jpeg("a"), m4a = "\0\0\0\u0018ftypM4A voix".getBytes(StandardCharsets.ISO_8859_1);
        refused(co.phoneFile(token, photo, entry, "PHOTO", PhoneFile.print(jpeg), jpeg), 404, "ENTRY_NOT_FOUND");
        ok(app("POST", ENTRIES, batch(entry(entry, "WORK", "\"files\":2"))));
        String office = co.signIn(co.gerant), page = "/api/field-entries/" + entry;
        assertThat((List<String>) JsonPath.read(ok(co.get(office, page)), "$.entry.warnings")).contains("FILES_COMING", "NO_POSITION").doesNotContain("NO_PHOTO");

        refused(co.phoneFile(token, photo, entry, "PHOTO", PhoneFile.print(m4a), jpeg), 400, "MEDIA_DAMAGED");
        refused(co.phoneFile(token, photo, entry, "PHOTO", PhoneFile.print(m4a), m4a), 400, "MEDIA_TYPE");
        assertThat(co.phoneFile(token, photo, entry, "PHOTO", PhoneFile.print(jpeg), jpeg).statusCode()).isEqualTo(201);
        assertThat(co.phoneFile(token, photo, entry, "PHOTO", PhoneFile.print(jpeg), jpeg).statusCode()).as("sent twice").isEqualTo(200);
        assertThat(co.phoneFile(token, voice, entry, "VOICE", PhoneFile.print(m4a), m4a).statusCode()).isEqualTo(201);
        byte[] third = jpeg("c");
        refused(co.phoneFile(token, UUID.randomUUID(), entry, "PHOTO", PhoneFile.print(third), third), 409, "TOO_MANY_PHOTOS");

        String seen = ok(co.get(office, page));
        assertThat((List<Object>) JsonPath.read(seen, "$.media[*].imported")).as("taken on site").containsExactly(false, false);
        assertThat((List<String>) JsonPath.read(seen, "$.media[*].mimeType")).containsExactlyInAnyOrder("image/jpeg", "audio/mp4");
        assertThat((List<String>) JsonPath.read(seen, "$.entry.warnings")).doesNotContain("FILES_COMING", "NO_PHOTO");
        assertThat((List<String>) JsonPath.read(ok(app("GET", ENTRIES, null)), "$.items[0].files")).containsExactlyInAnyOrder(photo.toString(), voice.toString());
    }

    @Test
    void theFilesOfAProblem_areOnItsTicket() {
        UUID problem = UUID.randomUUID();
        byte[] jpeg = jpeg("p"), m4a = "\0\0\0\u0018ftypM4A p".getBytes(StandardCharsets.ISO_8859_1);
        ok(app("POST", ENTRIES, batch(entry(problem, "PROBLEM", "\"category\":\"METEO\",\"files\":2"))));
        UUID id = UUID.randomUUID();
        assertThat(co.phoneFile(token, id, problem, "PHOTO", PhoneFile.print(jpeg), jpeg).statusCode()).isEqualTo(201);
        assertThat(co.phoneFile(token, id, problem, "PHOTO", PhoneFile.print(jpeg), jpeg).statusCode()).isEqualTo(200);
        assertThat(co.phoneFile(token, UUID.randomUUID(), problem, "VOICE", PhoneFile.print(m4a), m4a).statusCode()).isEqualTo(201);
        assertThat(jdbc.queryForList("select a.phase from ticket_attachment a join ticket t on t.id = a.ticket_id where t.org_id = ?", String.class, co.org))
                .containsExactlyInAnyOrder("BEFORE", "VOICE");
    }

    @Test
    void oneBadEntry_neverStopsTheOthers() {
        TestCompany elsewhere = new TestCompany(jdbc, encoder, port);
        UUID used = UUID.randomUUID(), other = co.member("CHEF_CHANTIER");
        jdbc.update("update project_member set can_upload = true where user_id = ?", other);
        ok(co.phone(co.phone(other), "POST", ENTRIES, batch(entry(used, "WORK", "\"note\":\"x\""))));
        String answer = ok(app("POST", ENTRIES, batch(
                entry(used, "WORK", "\"note\":\"x\""),
                entry(UUID.randomUUID(), "WORK", "\"note\":\"x\"").replace(co.site.toString(), elsewhere.site.toString()),
                entry(UUID.randomUUID(), "DANCE", "\"note\":\"x\""),
                entry(UUID.randomUUID(), "PAPER", "\"files\":1,\"paperKind\":\"LOVE\""),
                entry(UUID.randomUUID(), "WORK", "\"files\":1,\"position\":{\"lat\":999,\"lng\":1}"),
                entry(UUID.randomUUID(), "WORK", "\"note\":\"x\",\"unknownField\":1"))));
        assertThat((List<String>) JsonPath.read(answer, "$.results[*].code")).containsExactly("ENTRY_ID_USED", "PROJECT_NOT_FOUND", "ENTRY_KIND", "PAPER_KIND", null, null);
        assertThat((List<String>) JsonPath.read(answer, "$.results[*].state")).containsExactly("rejected", "rejected", "rejected", "rejected", "created", "created");

        jdbc.update("delete from user_role where user_id = ?", chef);
        assertThat(app("POST", ENTRIES, batch(entry(UUID.randomUUID(), "WORK", "\"note\":\"x\""))).statusCode()).as("no right any more").isEqualTo(403);
        assertThat(app("GET", ENTRIES, null).statusCode()).isEqualTo(403);
        assertThat(co.phoneFile(token, UUID.randomUUID(), used, "PHOTO", "0", new byte[1]).statusCode()).isEqualTo(403);
    }

    @Test
    void aWrongClock_isKeptAndShown_neverRefused() {
        UUID id = UUID.randomUUID();
        Instant wrong = Instant.now().plusSeconds(7200);
        ok(app("POST", ENTRIES, "{\"sentAt\":\"" + wrong + "\",\"entries\":[" + entry(id, "WORK", "\"note\":\"x\",\"capturedAt\":\"" + wrong + "\"") + "]}"));
        assertThat((List<String>) JsonPath.read(ok(co.get(co.signIn(co.gerant), "/api/field-entries/" + id)), "$.entry.warnings")).contains("CLOCK");
        assertThat(jdbc.queryForObject("select captured_at <= received_at and clock_gap_seconds between 7100 and 7300 from site_entry where id = ?", Boolean.class, id)).isTrue();
    }

    @Test
    void aPaper_isFiledByTheOffice_andTheAnswerComesBackToThePhone() {
        UUID paper = UUID.randomUUID(), work = UUID.randomUUID();
        ok(app("POST", ENTRIES, batch(entry(paper, "PAPER", "\"files\":1,\"paperKind\":\"OTHER\""), entry(work, "WORK", "\"note\":\"x\""))));
        String office = co.signIn(co.gerant);
        ok(co.post(office, "/api/field-entries/" + paper + "/accept", "{}"));
        ok(co.post(office, "/api/field-entries/" + work + "/refuse", "{\"reason\":\"Photo illisible\"}"));
        String mine = ok(app("GET", ENTRIES, null));
        assertThat((List<String>) JsonPath.read(mine, "$.items[?(@.id=='" + paper + "')].state")).containsExactly("ACCEPTED");
        assertThat((List<String>) JsonPath.read(mine, "$.items[?(@.id=='" + work + "')].reason")).containsExactly("Photo illisible");
        assertThat(count("facture where org_id = ?")).as("a paper without money makes no invoice; PaperToInvoiceTest has the others").isZero();

        UUID again = UUID.randomUUID();
        ok(app("POST", ENTRIES, batch(entry(again, "WORK", "\"note\":\"y\",\"correctsId\":\"" + work + "\""))));
        assertThat(co.text("select corrects_id from site_entry where id = ?", again)).isEqualTo(work.toString());
    }

    @Test
    void nothingChanged_costsNothing() {
        HttpResponse<String> first = app("GET", START, null);
        assertThat(co.phoneIfChanged(token, START, first.headers().firstValue("ETag").orElseThrow()).statusCode()).isEqualTo(304);
        jdbc.update("update project set name = 'PRJ-Z' where id = ?", co.site);
        assertThat(co.phoneIfChanged(token, START, first.headers().firstValue("ETag").orElseThrow()).statusCode()).isEqualTo(200);
    }

    /** docs/modules/project/fin-de-chantier.md FC4: noted before the closing, sent after. The photo often waits for a Wi-Fi. */
    @Test
    void whatWasNotedBeforeTheClosing_arrivesWhole() {
        String office = co.signIn(co.gerant), before = "\"capturedAt\":\"" + java.time.Instant.now().minusSeconds(3600) + "\",\"files\":1";
        UUID sent = UUID.randomUUID(), late = UUID.randomUUID(), problem = UUID.randomUUID(), voice = UUID.randomUUID();
        ok(app("POST", ENTRIES, batch(entry(sent, "WORK", before))));
        ok(co.post(office, "/api/projects/" + co.site + "/close", "{}"));

        ok(app("POST", ENTRIES, batch(entry(late, "WORK", before))));
        assertThat(ok(app("POST", ENTRIES, batch(entry(problem, "PROBLEM", "\"category\":\"METEO\"," + before))))).contains("created");
        assertThat(ok(app("POST", ENTRIES, batch(entry(voice, "MESSAGE", "\"note\":\"Il reste un trou\"," + before))))).contains("created");
        assertThat(ok(app("POST", ENTRIES, batch(entry(UUID.randomUUID(), "TEAM", "\"team\":[{\"trade\":\"Maçon\",\"count\":2,\"hours\":8}]," + before))))).contains("created");
        assertThat(ok(app("POST", ENTRIES, batch(entry(UUID.randomUUID(), "MESSAGE", "\"note\":\"Trop tard\""))))).as("said after the closing").contains("rejected");
        ok(app("POST", ENTRIES, batch(entry(UUID.randomUUID(), "PROBLEM", "\"category\":\"METEO\",\"note\":\"Trop tard\""))));
        assertThat(count("ticket where title like '%Trop tard%' and org_id = ?")).as("noted after the closing").isZero();
        java.util.Map<String, String> answers = new java.util.LinkedHashMap<>();
        java.util.Map.of("sent", sent, "late", late, "problem", problem, "voice", voice).forEach((what, id) -> {
            byte[] jpeg = jpeg(what);
            HttpResponse<String> r = co.phoneFile(token, UUID.randomUUID(), id, "PHOTO", PhoneFile.print(jpeg), jpeg);
            answers.put(what, r.statusCode() == 201 ? "kept" : r.body());
        });
        assertThat(answers).containsOnly(java.util.Map.entry("sent", "kept"), java.util.Map.entry("late", "kept"), java.util.Map.entry("problem", "kept"), java.util.Map.entry("voice", "kept"));
    }

    private HttpResponse<String> app(String method, String path, String body) { return co.phone(token, method, path, body); }

    private String entry(UUID id, String kind, String more) {
        return "{\"id\":\"" + id + "\",\"projectId\":\"" + co.site + "\",\"kind\":\"" + kind + "\"," + more + "}";
    }

    private static String batch(String... entries) { return "{\"entries\":[" + String.join(",", entries) + "]}"; }

    private static byte[] jpeg(String mark) { return ("\u00ff\u00d8\u00ff\u00e0" + mark).getBytes(StandardCharsets.ISO_8859_1); }

    private int count(String from) { return jdbc.queryForObject("select count(*) from " + from, Integer.class, co.org); }

    private static String example(String name) {
        try {
            return Files.readString(Path.of("../contract/mobile/examples/" + name + ".json"));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String oneLine(String json) { return json.lines().map(String::strip).reduce("", String::concat).replace("\": ", "\":"); }

    /** Every name of field, wherever it is: the same on both sides. */
    private static Set<String> shape(String json) {
        Set<String> out = new TreeSet<>();
        names(JsonPath.read(json, "$"), "", out);
        return out;
    }

    private static void names(Object o, String path, Set<String> out) {
        if (o instanceof Map<?, ?> m) m.forEach((k, v) -> { out.add(path + "." + k); names(v, path + "." + k, out); });
        else if (o instanceof List<?> l) l.forEach(v -> names(v, path + "[]", out));
    }
}
