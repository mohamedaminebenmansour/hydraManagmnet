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

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;

/** T391 (docs/modules/field/arrivee.md AR8 to AR12): « il manque » and « abîmé » are answered by a named person, and the site reads the answer. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class MobileArrivalProblemTest {

    private static final byte[] JPEG = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, 3, 9};

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private UUID buyer, keeper, order;
    private String token;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        jdbc.update("update project set kind = 'CHANTIER' where id = ?", co.site);
        UUID lead = co.member("CHEF_CHANTIER");
        jdbc.update("update project_member set can_upload = true where user_id = ?", lead);
        token = co.phone(lead);
        buyer = named(co.member("ACHAT"), "Acheteur Essai");
        keeper = named(co.member("MAGASIN"), "Magasinier Essai");
        order = co.id("insert into purchase_order (org_id, project_id, supplier_party_id, status, reference, ordered_at, created_by) values (?, ?, ?, 'DRAFT', 'BC-1', current_date, ?) returning id", co.org, co.site, co.supplier, buyer);
        UUID item = co.id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'T1', 'Tuyau', 'ml', ?) returning id", co.org, co.gerant);
        jdbc.update("insert into purchase_order_line (org_id, purchase_order_id, item_id, qty_ordered, uom, unit_price, created_by) values (?, ?, ?, 10, 'ml', 1, ?)", co.org, order, item, buyer);
        jdbc.update("update purchase_order set status = 'CONFIRMED' where id = ?", order);
    }

    private UUID named(UUID user, String name) {
        jdbc.update("update app_user set full_name = ? where id = ?", name, user);
        return user;
    }

    private UUID truck(String said, UUID order) {
        UUID id = UUID.randomUUID();
        assertThat(send(id, said, order)).containsExactly("created");
        return id;
    }

    private List<String> send(UUID id, String said, UUID order) {
        return JsonPath.read(ok(co.phone(token, "POST", "/api/mobile/entries", "{\"sentAt\":\"" + Instant.now() + "\",\"entries\":[{\"id\":\"" + id + "\",\"projectId\":\"" + co.site + "\",\"kind\":\"RECEPTION\",\"capturedAt\":\"" + Instant.now()
                + "\",\"files\":1,\"arrived\":\"" + said + "\"" + (order == null ? "" : ",\"orderId\":\"" + order + "\"") + "}]}")), "$.results[*].state");
    }

    private Map<String, Object> problem(UUID entry) {
        return jdbc.queryForMap("select t.id, t.title, t.description, t.assigned_to, t.status, (select x.user_id from ticket_told x where x.ticket_id = t.id) as told from delivery_problem d join ticket t on t.id = d.ticket_id where d.entry_id = ?", entry);
    }

    private String todo(UUID who) { return ok(co.get(co.signIn(who), "/api/my-actions")); }

    @Test
    void whoOrdered_hasIt_theStoreIsTold_andTheAnswerComesBackToTheSite() throws Exception {
        UUID id = truck("MISSING", order), photo = UUID.randomUUID();
        assertThat(send(id, "MISSING", order)).as("sent twice = one").containsExactly("duplicate");
        ok(co.phoneFile(token, photo, id, "PHOTO", PhoneFile.print(JPEG), JPEG));
        Map<String, Object> p = problem(id);
        assertThat(p).containsEntry("assigned_to", buyer).containsEntry("told", keeper);
        assertThat((String) p.get("title")).contains("Livraison incomplète (BC-1, Fournisseur ST-1)");
        assertThat(jdbc.queryForObject("select count(*) from ticket where org_id = ?", Integer.class, co.org)).isEqualTo(1);
        assertThat(todo(buyer)).contains(p.get("id").toString());
        assertThat(todo(keeper)).contains(p.get("id").toString());
        assertThat(todo(co.member("CONDUCTEUR"))).as("nobody else is asked").doesNotContain(p.get("id").toString());
        assertThat(ok(co.get(co.signIn(buyer), "/api/tickets/" + p.get("id") + "/photos"))).as("the photo is where the answer is written").contains("BEFORE");

        String mine = ok(co.phone(token, "GET", "/api/mobile/entries", null));
        assertThat(JsonPath.<Map<String, Object>>read(mine, "$.items[0].answer")).containsEntry("state", "OPEN").containsEntry("who", "Acheteur Essai").hasSize(2);
        ok(co.post(co.signIn(keeper), "/api/tickets/" + p.get("id") + "/resolve", "{\"note\":\"Le reste arrive demain matin\"}"));
        mine = ok(co.phone(token, "GET", "/api/mobile/entries", null));
        assertThat(JsonPath.<Map<String, Object>>read(mine, "$.items[0].answer")).containsEntry("state", "SOLVED").containsEntry("said", "Le reste arrive demain matin").containsKey("at");
        String given = Files.readString(Path.of("../contract/mobile/examples/arrival-mine-response.json"));
        assertThat(JsonPath.<Map<String, Object>>read(mine, "$.items[0].answer").keySet()).as("as in the contract").isEqualTo(JsonPath.<Map<String, Object>>read(given, "$.items[1].answer").keySet());
        assertThat(todo(buyer)).as("answered by one of the two: finished for both").doesNotContain(p.get("id").toString());
        assertThat(JsonPath.<Map<String, Object>>read(ok(co.get(co.signIn(co.gerant), "/api/field-entries/" + id)), "$.arrival.problem")).containsEntry("open", false).containsEntry("has", "Acheteur Essai").containsEntry("told", "Magasinier Essai");
    }

    @Test
    void whenAllIsThere_nobodyIsAsked_andAnOlderPhoneStillSends() {
        truck("ALL", order);
        truck("SOMETHING_NEW", order);
        assertThat(jdbc.queryForObject("select count(*) from ticket where org_id = ?", Integer.class, co.org)).isZero();
        assertThat(ok(co.phone(token, "GET", "/api/mobile/entries", null))).doesNotContain("\"answer\"");
    }

    /** The company chooses; who said it never answers to himself; nobody there, and the truck comes in all the same. */
    @Test
    void theSettingOfTheCompany_andPeopleWhoAreAway() {
        String office = co.signIn(co.gerant);
        assertThat(JsonPath.<Map<String, Object>>read(ok(co.get(office, "/api/delivery-settings")), "$")).containsEntry("answers", "ORDERER").containsEntry("tellOther", true);
        ok(co.put(office, "/api/delivery-settings", "{\"answers\":\"STORE\",\"tellOther\":false}"));
        assertThat(problem(truck("DAMAGED", order))).containsEntry("assigned_to", keeper).containsEntry("told", null);
        assertThat((String) problem(truck("DAMAGED", null)).get("title")).as("no order named").contains("Livraison abîmée").doesNotContain("(");
        jdbc.update("update app_user set absent_until = current_date + 3 where id = ?", keeper);
        assertThat(problem(truck("DAMAGED", order))).as("the storekeeper is away").containsEntry("assigned_to", buyer);
        jdbc.update("update app_user set is_active = false where id in (?, ?)", keeper, buyer);
        assertThat(problem(truck("DAMAGED", order))).as("nobody buys: the gérant").containsEntry("assigned_to", co.gerant);
        assertThat(co.put(office, "/api/delivery-settings", "{\"answers\":\"ME\"}").statusCode()).isEqualTo(400);
    }

    @Test
    void theWrongPerson_andTheOtherCompany_seeNothing() {
        UUID id = truck("DAMAGED", order), ticket = (UUID) problem(id).get("id");
        TestCompany other = new TestCompany(jdbc, encoder, port);
        assertThat(other.get(other.signIn(other.gerant), "/api/tickets/" + ticket).statusCode()).isEqualTo(404);
        assertThat(ok(other.get(other.signIn(other.gerant), "/api/my-actions"))).doesNotContain(ticket.toString());
        ok(other.put(other.signIn(other.gerant), "/api/delivery-settings", "{\"answers\":\"STORE\",\"tellOther\":true}"));
        assertThat((String) JsonPath.read(ok(co.get(co.signIn(co.gerant), "/api/delivery-settings")), "$.answers")).isEqualTo("ORDERER");
        assertThat(co.get(co.signIn(buyer), "/api/delivery-settings").statusCode()).as("the rules of the company").isEqualTo(403);
        assertThat(co.put(co.signIn(keeper), "/api/delivery-settings", "{\"answers\":\"STORE\",\"tellOther\":true}").statusCode()).isEqualTo(403);
        assertThat(co.post(co.signIn(co.member("CHEF_CHANTIER")), "/api/tickets/" + ticket + "/resolve", "{\"note\":\"Je réponds à sa place\"}").statusCode()).as("not asked, does not check").isEqualTo(403);
    }
}
