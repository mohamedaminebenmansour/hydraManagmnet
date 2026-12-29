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
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;

/** T372 (docs/modules/field/arrivee.md AR1 to AR5): the site names the order and says what it sees; the office decides; a truck is never stopped. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MobileArrivalTest {

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 1, 3};

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private UUID item, store, supplier;
    private String token, office;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        UUID lead = co.member("CHEF_CHANTIER");
        jdbc.update("update project set kind = 'CHANTIER' where id = ?", co.site);
        jdbc.update("update project_member set can_upload = true where user_id = ?", lead);
        token = co.phone(lead);
        office = co.signIn(co.gerant);
        item = co.id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'T1', 'Tuyau PVC 110', 'ml', ?) returning id", co.org, co.gerant);
        store = co.id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt', ?) returning id", co.org, co.site, co.gerant);
        supplier = co.id("insert into party (org_id, name, type) values (?, 'Fournisseur Essai', 'SUPPLIER') returning id", co.org);
    }

    private UUID order(TestCompany of, UUID site, String status) {
        UUID order = of.id("insert into purchase_order (org_id, project_id, supplier_party_id, status, reference, ordered_at, expected_at, created_by) values (?, ?, (select id from party where org_id = ? and name = 'Fournisseur Essai'), 'DRAFT', 'BC-1', current_date, date '2030-01-15', ?) returning id",
                of.org, site, of.org, of.gerant);
        jdbc.update("insert into purchase_order_line (org_id, purchase_order_id, item_id, qty_ordered, uom, unit_price, created_by) select org_id, ?, id, 100, uom, 45.777, created_by from stock_item where org_id = ? limit 1", order, of.org);
        jdbc.update("update purchase_order set status = ? where id = ?", status, order);
        return order;
    }

    private String truck(UUID id, UUID order, String said, int files) {
        return "{\"id\":\"" + id + "\",\"projectId\":\"" + co.site + "\",\"kind\":\"RECEPTION\",\"capturedAt\":\"" + Instant.now() + "\",\"files\":" + files
                + (order == null ? "" : ",\"orderId\":\"" + order + "\"") + (said == null ? "" : ",\"arrived\":\"" + said + "\"") + "}";
    }

    private List<String> send(String... entries) {
        return JsonPath.read(ok(co.phone(token, "POST", "/api/mobile/entries", "{\"sentAt\":\"" + Instant.now() + "\",\"entries\":[" + String.join(",", entries) + "]}")), "$.results[*].state");
    }

    private String seen(UUID id) { return ok(co.get(office, "/api/field-entries/" + id)); }

    @Test
    void theOrdersAwaitedHere_areProposed_withoutAPrice() {
        UUID here = order(co, co.site, "CONFIRMED");
        order(co, co.site, "DRAFT");
        order(co, co.id("insert into project (org_id, code, name, kind, created_by) values (?, 'P9', 'Autre', 'CHANTIER', ?) returning id", co.org, co.gerant), "CONFIRMED");
        String start = ok(co.phone(token, "GET", "/api/mobile/start", null));
        assertThat(JsonPath.<List<String>>read(start, "$.sites[*].awaited[*].id")).containsExactly(here.toString());
        assertThat(JsonPath.<Map<String, Object>>read(start, "$.sites[0].awaited[0].lines[0]")).containsEntry("item", "Tuyau PVC 110").containsEntry("left", 100).containsEntry("unit", "ml").hasSize(3);
        assertThat(start).doesNotContain("45.777");
    }

    @Test
    void whatTheSiteSaid_reachesTheOffice_onceWithItsPhoto_andOnlyTheOfficeReceives() {
        UUID order = order(co, co.site, "CONFIRMED"), id = UUID.randomUUID(), photo = UUID.randomUUID();
        String truck = truck(id, order, "MISSING", 1);
        assertThat(send(truck)).containsExactly("created");
        assertThat(send(truck)).as("sent twice").containsExactly("duplicate");
        ok(co.phoneFile(token, photo, id, "PHOTO", PhoneFile.print(JPEG), JPEG));
        String d = seen(id);
        assertThat(JsonPath.<Map<String, Object>>read(d, "$.arrival")).containsEntry("said", "MISSING").containsEntry("orderId", order.toString()).containsEntry("order", "BC-1 — Fournisseur Essai");
        assertThat(JsonPath.<List<String>>read(d, "$.entry.warnings")).contains("MISSING");
        assertThat(jdbc.queryForObject("select count(*) from stock_move where org_id = ?", Integer.class, co.org)).as("the phone never moves the stock").isZero();
        String line = jdbc.queryForObject("select id::text from purchase_order_line where purchase_order_id = ?", String.class, order);
        ok(co.post(office, "/api/field-entries/" + id + "/accept", "{\"reception\":{\"locationId\":\"" + store + "\",\"bcId\":\"" + order + "\",\"partyId\":\"" + supplier
                + "\",\"reference\":\"BL-1\",\"lines\":[{\"bcLineId\":\"" + line + "\",\"itemId\":\"" + item + "\",\"quantity\":40,\"uom\":\"ml\"}]}}"));
        assertThat(JsonPath.<List<Integer>>read(ok(co.phone(token, "GET", "/api/mobile/start", null)), "$.sites[*].awaited[*].lines[*].left")).as("the rest is still awaited").containsExactly(60);
    }

    /** AR2: an order closed, unknown, of another chantier or of another company, a word of tomorrow, no photo: it comes in all the same. */
    @Test
    void aTruck_isNeverStopped() {
        TestCompany other = new TestCompany(jdbc, encoder, port);
        other.id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'T1', 'Tuyau', 'ml', ?) returning id", other.org, other.gerant);
        UUID closed = order(co, co.site, "CLOSED"), theirs = order(other, other.site, "CONFIRMED");
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID(), old = UUID.randomUUID(), empty = UUID.randomUUID();
        assertThat(send(truck(a, closed, "ALL", 0), truck(b, theirs, "DAMAGED", 0), truck(c, UUID.randomUUID(), "SOMETHING_NEW", 1), truck(old, null, null, 1), truck(empty, null, null, 0)))
                .containsExactly("created", "created", "created", "created", "rejected");
        assertThat((String) JsonPath.read(seen(a), "$.arrival.orderId")).isEqualTo(closed.toString());
        assertThat((Object) JsonPath.read(seen(b), "$.arrival.orderId")).as("the order of another company is never kept").isNull();
        assertThat(seen(b)).doesNotContain(theirs.toString());
        assertThat(seen(c)).doesNotContain("\"arrival\"");
        assertThat(seen(old)).doesNotContain("\"arrival\"");
    }

    @Test
    void theWrongPerson_andTheOtherCompany_seeNothing() {
        UUID order = order(co, co.site, "CONFIRMED"), id = UUID.randomUUID();
        send(truck(id, order, "ALL", 0));
        TestCompany other = new TestCompany(jdbc, encoder, port);
        assertThat(ok(other.phone(other.phone(other.member("CHEF_CHANTIER")), "GET", "/api/mobile/start", null))).doesNotContain(order.toString());
        assertThat(ok(co.phone(co.phone(co.member("DOC_CTRL")), "GET", "/api/mobile/start", null))).as("who may not write on site").doesNotContain(order.toString());
        assertThat(other.get(other.signIn(other.gerant), "/api/field-entries/" + id).statusCode()).isEqualTo(404);
    }

    /** The files of the contract, the same in hydra_v0. */
    @Test
    void theExample_isReceived() throws IOException {
        UUID order = order(co, co.site, "CONFIRMED");
        String p = "00000000-0000-4000-8000-0000000000";
        String sent = Files.readString(Path.of("../contract/mobile/examples/arrival-entries-request.json")).replace(p + "a1", co.site.toString()).replace(p + "e1", order.toString())
                .replace(p + "51", UUID.randomUUID().toString()).replace(p + "52", UUID.randomUUID().toString());
        assertThat(JsonPath.<List<String>>read(ok(co.phone(token, "POST", "/api/mobile/entries", sent)), "$.results[*].state")).containsExactly("created", "created");
        String start = ok(co.phone(token, "GET", "/api/mobile/start", null)), given = Files.readString(Path.of("../contract/mobile/examples/arrival-start-response.json"));
        assertThat(JsonPath.<Map<String, Object>>read(start, "$.sites[0].awaited[0]").keySet()).isEqualTo(JsonPath.<Map<String, Object>>read(given, "$.sites[0].awaited[0]").keySet());
    }
}
