package tn.hydra.takeout;

import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import tn.hydra.support.OneOfEach;
import tn.hydra.support.WebCompany;

import java.io.ByteArrayInputStream;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;

/** T201 (docs/modules/platform/partir-et-support.md PA1 to PA10). Invented data only. */
class TakeoutTest extends WebCompany {

    private static final String PLACE = "/api/company/takeout";
    private final TakeoutLists lists = new TakeoutLists();

    private HttpResponse<String> ask(String session, UUID id, String password) { return post(session, PLACE, "{\"id\":\"" + id + "\",\"password\":\"" + password + "\"}"); }

    private byte[] take(String session) throws Exception {
        UUID id = UUID.randomUUID();
        ok(ask(session, id, secret));
        return file(session, id);
    }

    private byte[] file(String session, UUID id) throws Exception {
        HttpResponse<byte[]> r = HttpClient.newHttpClient().send(HttpRequest.newBuilder(uri(PLACE + "/" + id + "/file")).header("Cookie", session).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
        assertThat(r.statusCode()).as(new String(r.body(), 0, Math.min(300, r.body().length))).isEqualTo(200);
        assertThat(r.headers().firstValue("content-disposition").orElse("")).contains("hydra-mes-donnees-").contains(".zip");
        return r.body();
    }

    private static Map<String, byte[]> open(byte[] zip) throws Exception {
        Map<String, byte[]> all = new LinkedHashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(zip), StandardCharsets.UTF_8)) {
            for (ZipEntry e = in.getNextEntry(); e != null; e = in.getNextEntry()) all.put(e.getName(), in.readAllBytes());
        }
        return all;
    }

    /** Every sheet, by its name: its lines, title included, as Excel shows them. */
    private static Map<String, List<String>> sheets(Map<String, byte[]> zip) throws Exception {
        Map<String, List<String>> all = new LinkedHashMap<>();
        DataFormatter shown = new DataFormatter();
        for (var e : zip.entrySet()) {
            if (!e.getKey().endsWith(".xlsx")) continue;
            try (XSSFWorkbook book = new XSSFWorkbook(new ByteArrayInputStream(e.getValue()))) {
                for (Sheet s : book) {
                    List<String> lines = new java.util.ArrayList<>();
                    for (Row row : s) {
                        StringBuilder line = new StringBuilder();
                        row.forEach(c -> line.append(shown.formatCellValue(c)).append('|'));
                        lines.add(line.toString());
                    }
                    all.put(e.getKey() + " > " + s.getSheetName(), lines);
                }
            }
        }
        return all;
    }

    @Test
    void eachCompanyOfTheServer_leavesWithItsLines_andNoneOfTheOthers() throws Exception {
        record Company(UUID org, String session, Map<String, UUID> ids) { }
        // The same names in both: only the numbers of HYDRA tell them apart.
        OneOfEach mine = OneOfEach.in(jdbc, org, site, gerantId);
        Company one = new Company(org, signIn(gerantId), mine.ids());
        UUID boss = company("SOC-A"), second = project("PRJ-A", boss);
        Company two = new Company(org, signIn(boss), OneOfEach.in(jdbc, org, second, boss).ids());

        for (Company c : List.of(one, two)) {
            Company other = c == one ? two : one;
            Map<String, List<String>> sheets = sheets(open(take(c.session())));
            for (var book : lists.books().entrySet())
                for (TakeoutLists.Sheet s : book.getValue()) {
                    List<String> lines = sheets.get(book.getKey() + ".xlsx > " + s.name());
                    assertThat(lines).as(s.table()).isNotNull();
                    // The history goes on while this test reads: the download itself, its password…
                    if (List.of("event_log", "change_log", "data_takeout").contains(s.table())) assertThat(lines.size()).as(s.table()).isGreaterThan(1);
                    else assertThat(lines.size() - 1).as(s.table()).isEqualTo(jdbc.queryForObject("select count(*) from " + s.table() + " x where " + lists.of(c.org(), s), Integer.class));
                    if (!s.shared() && !s.table().equals("role_permission") && !s.table().equals("process_template_step") && mine.ids().containsKey(s.table())) assertThat(lines.size()).as("one record at least of " + s.table()).isGreaterThan(1);
                }
            String all = sheets.values().stream().map(l -> String.join("\n", l)).collect(Collectors.joining("\n"));
            assertThat(all).contains(c.org().toString()).doesNotContain(other.org().toString());
            other.ids().forEach((table, id) -> assertThat(all).as("a record of the other company: " + table).doesNotContain(id.toString()));
        }
    }

    @Test
    void theFilesAreInside_aLostOneIsNamed_andNoSecretLeaves() throws Exception {
        OneOfEach.in(jdbc, org, site, gerantId);
        String key = "takeout-" + UUID.randomUUID();
        Files.createDirectories(Path.of("target/test-files"));
        Files.write(Path.of("target/test-files", key), PHOTO);
        jdbc.update("update document_revision set storage_key = ?, file_name = 'Plan n° 3 / réseau.png' where document_id in (select id from document where org_id = ?)", key, org);
        UUID doc = id("select id from document where org_id = ? limit 1", org);
        id("insert into document_revision (document_id, rev_label, file_name, storage_key, created_by) values (?, 'PERDU', 'contrat.pdf', ?, ?) returning id", doc, "gone-" + UUID.randomUUID(), gerantId);
        String hash = jdbc.queryForObject("select password_hash from app_user where id = ?", String.class, gerantId);

        String gerant = signIn(gerantId);
        Map<String, byte[]> zip = open(take(gerant));
        String plan = zip.keySet().stream().filter(n -> n.endsWith("Plan-n-3-reseau.png")).findFirst().orElseThrow();
        assertThat(zip.get(plan)).isEqualTo(PHOTO);
        String readMe = new String(zip.get("LISEZ-MOI.txt"), StandardCharsets.UTF_8);
        assertThat(readMe).contains("FICHIERS ABSENTS").contains("contrat.pdf").contains("Personnes : ").contains("Rien n'a été effacé").contains("Montant reçu");
        String all = sheets(zip).values().stream().map(l -> String.join("\n", l)).collect(Collectors.joining("\n"));
        assertThat(all).doesNotContain(hash).contains("ABSENT").contains("Écrit par");
        assertThat(jdbc.queryForObject("select missing from data_takeout where org_id = ? and lines > 0", Integer.class, org)).isGreaterThanOrEqualTo(1);
        assertThat((String) at(get(gerant, PLACE), "$.past[0].takenAt")).isNotBlank();
        assertThat(jdbc.queryForList("select action from event_log where org_id = ?", String.class, org)).contains("DATA_TAKEOUT_ASKED", "DATA_TAKEN_OUT");
    }

    /** SK1 of docs/modules/field/sons-gardes.md: nobody hears a private message, the gérant neither, before he puts it back. The download is one more door. */
    @Test
    void aPrivateVoice_staysOut_andTheReadMeSaysIt() throws Exception {
        String gerant = signIn(gerantId), voices = "/api/voices";
        byte[] family = ("OggS" + "family".repeat(20)).getBytes(StandardCharsets.UTF_8), work = ("OggS" + "work".repeat(20)).getBytes(StandardCharsets.UTF_8);
        String hidden = null;
        for (byte[] sound : List.of(family, work)) {
            String m = text(ok(form(gerant, voices, "message", "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + site + "\",\"source\":\"WHATSAPP\",\"senderName\":\"Personne A\"}",
                    "files", List.of(new Sent("PTT.opus", "audio/ogg", sound)))), "$.id");
            if (hidden == null) hidden = voices + "/" + m + "/parts/" + id("select id from site_message_part where message_id = ?::uuid and sha256 is not null", m);
        }
        ok(post(gerant, hidden + "/hide", "{\"text\":\"Il parle de sa famille\"}"));

        Map<String, byte[]> zip = open(take(gerant));
        assertThat(zip.values()).noneMatch(b -> java.util.Arrays.equals(b, family)).anyMatch(b -> java.util.Arrays.equals(b, work));
        assertThat(new String(zip.get("LISEZ-MOI.txt"), StandardCharsets.UTF_8)).contains("MESSAGES PRIVÉS : 1").doesNotContain("FICHIERS ABSENTS");
    }

    @Test
    void onlyTheGerant_withThePassword_andForTenMinutes() throws Exception {
        String gerant = signIn(gerantId), finance = signIn(user("FINANCE", false)), almost = signIn(user("OWNER", false));     // every right, but not the gérant
        for (String no : List.of(finance, almost)) {
            refused(get(no, PLACE), 403, "FORBIDDEN");
            refused(ask(no, UUID.randomUUID(), secret), 403, "FORBIDDEN");
        }
        UUID id = UUID.randomUUID();
        refused(ask(gerant, id, "x"), 409, "WRONG_PASSWORD");
        refused(get(gerant, PLACE + "/" + id + "/file"), 404, "TAKEOUT_NOT_FOUND");
        ok(ask(gerant, id, secret));
        ok(ask(gerant, id, secret));                                                                    // sent twice: one
        assertThat(jdbc.queryForObject("select count(*) from data_takeout where org_id = ?", Integer.class, org)).isEqualTo(1);
        refused(get(almost, PLACE + "/" + id + "/file"), 403, "FORBIDDEN");
        UUID mine = org;
        String neighbour = signIn(company("SOC-B"));
        refused(get(neighbour, PLACE + "/" + id + "/file"), 404, "TAKEOUT_NOT_FOUND");
        refused(ask(neighbour, id, secret), 404, "TAKEOUT_NOT_FOUND");                                  // the number of somebody else
        jdbc.update("update data_takeout set asked_at = now() - interval '11 minutes' where org_id = ?", mine);
        refused(get(gerant, PLACE + "/" + id + "/file"), 409, "TAKEOUT_TOO_LATE");
        for (int i = 0; i < 4; i++) refused(ask(gerant, UUID.randomUUID(), "x"), 409, "WRONG_PASSWORD");
        refused(ask(gerant, UUID.randomUUID(), secret), 429, "TOO_MANY_ATTEMPTS");
    }

    @Test
    void oneDownloadAtATime_andNothingIsErased() throws Exception {
        String gerant = signIn(gerantId);
        UUID id = UUID.randomUUID();
        ok(ask(gerant, id, secret));
        // Somebody else of the company is already taking it.
        CompletableFuture<Void> held = new CompletableFuture<>(), go = new CompletableFuture<>();
        Thread other = Thread.ofVirtual().start(() -> jdbc.execute((org.springframework.jdbc.core.ConnectionCallback<Void>) c -> {
            c.setAutoCommit(false);
            c.createStatement().execute("select pg_advisory_xact_lock(hashtext('data_takeout'), hashtext('" + org + "'))");
            held.complete(null);
            go.join();
            c.rollback();
            c.setAutoCommit(true);
            return null;
        }));
        held.join();
        refused(get(gerant, PLACE + "/" + id + "/file"), 409, "TAKEOUT_RUNNING");
        go.complete(null);
        other.join();
        int before = jdbc.queryForObject("select count(*) from project where org_id = ?", Integer.class, org);
        assertThat(file(gerant, id)).isNotEmpty();
        assertThat(jdbc.queryForObject("select count(*) from project where org_id = ?", Integer.class, org)).isEqualTo(before);
    }

    @Test
    void aLongTextGoesBesideTheSheet_andNothingIsCut() throws Exception {
        String text = "é".repeat(40_000);
        jdbc.update("insert into event_log (org_id, action, details) values (?, 'LOGOUT', jsonb_build_object('x', ?::text))", org, text);
        Map<String, byte[]> zip = open(take(signIn(gerantId)));
        assertThat(new String(zip.get("textes/texte-1.txt"), StandardCharsets.UTF_8)).contains(text);
        assertThat(String.join("\n", sheets(zip).get("10 Historique.xlsx > Actions"))).contains("voir textes/texte-1.txt");
    }
}
