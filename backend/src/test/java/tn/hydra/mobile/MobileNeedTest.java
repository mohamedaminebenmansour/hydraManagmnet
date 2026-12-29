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
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.refused;

/** T371 (docs/modules/field/besoin.md BE-15, BE-16): « Il me faut » and « J'ai pris » of the phone are the request that exists, never a second one. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MobileNeedTest {

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 2}, VOICE = {0, 0, 0, 24, 'f', 't', 'y', 'p', 'M', '4', 'A', ' ', 1};

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private UUID lead, item, store;
    private String token, keeper;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        lead = co.member("CHEF_CHANTIER");
        jdbc.update("update project set kind = 'CHANTIER' where id = ?", co.site);
        jdbc.update("update project_member set can_upload = true where user_id = ?", lead);
        token = co.phone(lead);
        keeper = co.signIn(co.member("MAGASIN"));
        item = co.id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'T1', 'Tuyau PVC 110', 'ml', ?) returning id", co.org, co.gerant);
        store = co.id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt', ?) returning id", co.org, co.site, co.gerant);
    }

    private String need(UUID id, String need, String more) {
        return "{\"id\":\"" + id + "\",\"projectId\":\"" + co.site + "\",\"kind\":\"NEED\",\"capturedAt\":\"" + Instant.now() + "\"" + more + (need == null ? "" : ",\"need\":{" + need + "}") + "}";
    }

    private String send(String... entries) { return ok(co.phone(token, "POST", "/api/mobile/entries", "{\"sentAt\":\"" + Instant.now() + "\",\"entries\":[" + String.join(",", entries) + "]}")); }

    private static List<String> states(String answer) { return JsonPath.read(answer, "$.results[*].state"); }

    private String thing() { return "\"kind\":\"MATERIAL\",\"itemId\":\"" + item + "\",\"words\":\"Tuyau PVC 110\""; }

    private <T> T mine(UUID id, String field) { return JsonPath.<List<T>>read(ok(co.phone(token, "GET", "/api/mobile/entries", null)), "$.items[?(@.id == '" + id + "')]." + field).getFirst(); }

    private void stock(int quantity) {
        ok(co.post(co.signIn(co.gerant), "/api/stock/moves", "{\"moveType\":\"IN\",\"qty\":" + quantity + ",\"toLocationId\":\"" + store + "\",\"itemId\":\"" + item + "\",\"projectId\":\"" + co.site + "\",\"note\":\"Début\"}"));
    }

    private BigDecimal balance() { return jdbc.queryForObject("select coalesce(sum(balance_qty), 0) from stock_balance where item_id = ? and location_id = ?", BigDecimal.class, item, store); }

    @Test
    void asked_onTheRequestThatExists_once_andItsProgressComesBack() {
        UUID id = UUID.randomUUID();
        String asked = need(id, thing(), ",\"quantity\":100,\"files\":0");
        assertThat(states(send(asked))).containsExactly("created");
        assertThat(states(send(asked))).as("sent twice").containsExactly("duplicate");
        assertThat(jdbc.queryForMap("select kind, what, unit, asked_by, taken from site_request where id = ?", id)).containsEntry("what", "Tuyau PVC 110").containsEntry("unit", "ml").containsEntry("asked_by", lead).containsEntry("taken", false);
        assertThat(jdbc.queryForObject("select count(*) from site_entry where org_id = ?", Integer.class, co.org)).as("never a second copy").isZero();
        assertThat((String) mine(id, "kind")).isEqualTo("NEED");
        assertThat((String) mine(id, "stateLabel")).isNotBlank();
    }

    @Test
    void onlyAPhotoOrAVoice_isEnough_andTheFilesComeAfter() {
        UUID id = UUID.randomUUID(), photo = UUID.randomUUID(), voice = UUID.randomUUID();
        assertThat(states(send(need(id, "\"kind\":\"MATERIAL\"", ",\"files\":2")))).containsExactly("created");
        ok(co.phoneFile(token, photo, id, "PHOTO", PhoneFile.print(JPEG), JPEG));
        ok(co.phoneFile(token, photo, id, "PHOTO", PhoneFile.print(JPEG), JPEG));
        ok(co.phoneFile(token, voice, id, "VOICE", PhoneFile.print(VOICE), VOICE));
        ok(co.phoneFile(token, voice, id, "VOICE", PhoneFile.print(VOICE), VOICE));
        assertThat(jdbc.queryForObject("select count(*) from site_request_photo where request_id = ?", Integer.class, id)).as("a photo sent twice is one").isEqualTo(1);
        String seen = ok(co.get(co.signIn(co.gerant), "/api/site-requests/" + id));
        assertThat((Boolean) JsonPath.read(seen, "$.voice")).isTrue();
        assertThat(JsonPath.<List<String>>read(seen, "$.photos")).hasSize(1);
        String colleague = co.phone(co.member("CHEF_CHANTIER"));
        assertThat(co.phoneFile(colleague, UUID.randomUUID(), id, "PHOTO", PhoneFile.print(JPEG), JPEG).statusCode()).as("only who asked").isEqualTo(404);
    }

    @Test
    void nothingAskedIsLost_whenTheListChangedMeanwhile() {
        UUID gone = UUID.randomUUID(), late = UUID.randomUUID(), empty = UUID.randomUUID();
        jdbc.update("update stock_item set active = false where id = ?", item);
        String answer = send(need(gone, thing(), ",\"quantity\":3,\"uom\":\"ml\",\"files\":0"), need(late, "\"kind\":\"PEOPLE\",\"words\":\"Maçon\",\"neededOn\":\"2020-01-01\"", ",\"quantity\":2,\"files\":0"), need(empty, null, ",\"files\":0"));
        assertThat(states(answer)).containsExactly("created", "created", "rejected");
        assertThat(jdbc.queryForMap("select what, item_id, unit from site_request where id = ?", gone)).containsEntry("what", "Tuyau PVC 110").containsEntry("item_id", null).containsEntry("unit", "ml");
        assertThat(jdbc.queryForObject("select needed_on >= current_date - 1 from site_request where id = ?", Boolean.class, late)).isTrue();
    }

    /** « J'ai pris »: nobody decides, the stock moves only when the storekeeper writes the exit, and nothing else may be done with it. */
    @Test
    void taken_waitsForTheStorekeeper_whoWritesTheExit() {
        stock(50);
        UUID id = UUID.randomUUID();
        assertThat(states(send(need(id, thing() + ",\"taken\":true", ",\"quantity\":12,\"files\":0")))).containsExactly("created");
        assertThat(balance()).isEqualByComparingTo("50");
        assertThat((String) mine(id, "stateLabel")).startsWith("Déjà pris, sortie à écrire au dépôt");
        assertThat((Boolean) mine(id, "taken")).isTrue();
        String key = "{\"key\":\"" + UUID.randomUUID() + "\",\"locationId\":\"" + store + "\"}";
        refused(co.post(keeper, "/api/site-requests/" + id + "/to-buy", "{}"), 409, "REQUEST_TAKEN");
        refused(co.post(keeper, "/api/site-requests/" + id + "/move", key), 409, "REQUEST_TAKEN");
        ok(co.post(keeper, "/api/site-requests/" + id + "/give", key));
        ok(co.post(keeper, "/api/site-requests/" + id + "/give", key));
        assertThat(balance()).isEqualByComparingTo("38");
        assertThat((String) mine(id, "stateLabel")).isEqualTo("Pris, sortie écrite au dépôt.");
        assertThat((String) mine(id, "step")).isEqualTo("DONE");
    }

    @Test
    void theWrongPerson_andTheOtherCompany_writeNothing() {
        TestCompany other = new TestCompany(jdbc, encoder, port);
        UUID id = UUID.randomUUID();
        String theirs = other.phone(other.member("CHEF_CHANTIER")), body = "{\"sentAt\":\"" + Instant.now() + "\",\"entries\":[" + need(id, thing(), ",\"quantity\":1,\"files\":1") + "]}";
        assertThat(states(ok(other.phone(theirs, "POST", "/api/mobile/entries", body)))).containsExactly("rejected");
        String reader = co.phone(co.member("DOC_CTRL"));
        assertThat(states(ok(co.phone(reader, "POST", "/api/mobile/entries", body)))).containsExactly("rejected");
        send(need(id, thing(), ",\"quantity\":1,\"files\":1"));
        assertThat(other.phoneFile(theirs, UUID.randomUUID(), id, "PHOTO", PhoneFile.print(JPEG), JPEG).statusCode()).isEqualTo(404);
        assertThat(ok(other.phone(theirs, "GET", "/api/mobile/start", null))).doesNotContain("Tuyau PVC 110");
        assertThat(ok(other.phone(theirs, "GET", "/api/mobile/entries", null))).doesNotContain(id.toString());
        assertThat(jdbc.queryForObject("select count(*) from site_request where org_id = ?", Integer.class, other.org)).isZero();
    }

    /** The files of the contract, the same in hydra_v0. */
    @Test
    void theExample_isReceived_andTheUsualThingsComeFirst() throws IOException {
        String p = "00000000-0000-4000-8000-0000000000", example = Files.readString(Path.of("../contract/mobile/examples/need-entries-request.json"));
        String ready = example.replace(p + "a1", co.site.toString()).replace(p + "f1", item.toString());
        for (int i = 41; i <= 43; i++) ready = ready.replace(p + i, UUID.randomUUID().toString());
        assertThat(states(ok(co.phone(token, "POST", "/api/mobile/entries", ready)))).containsExactly("created", "created", "created");
        String start = ok(co.phone(token, "GET", "/api/mobile/start", null));
        assertThat(JsonPath.<List<String>>read(start, "$.sites[0].usual")).containsExactly(item.toString());
        assertThat(JsonPath.<String>read(start, "$.things[0].picture")).isEqualTo("layPipe");
        String given = Files.readString(Path.of("../contract/mobile/examples/need-start-response.json"));
        assertThat(JsonPath.<java.util.Map<String, Object>>read(start, "$.things[0]").keySet()).isEqualTo(JsonPath.<java.util.Map<String, Object>>read(given, "$.things[0]").keySet());
    }
}
