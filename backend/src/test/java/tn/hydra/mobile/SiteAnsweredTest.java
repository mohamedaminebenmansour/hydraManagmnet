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

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;

/** T210 (docs/modules/field/le-chantier-recoit.md, SR1 to SR4). Invented data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SiteAnsweredTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private UUID chef;
    private String token, office, site;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        chef = co.member("CHEF_CHANTIER");
        jdbc.update("update project set kind = 'CHANTIER' where id = ?", co.site);
        jdbc.update("update project_member set can_upload = true where user_id = ?", chef);
        jdbc.update("update app_user set full_name = 'Gérant Exemple' where id = ?", co.gerant);
        token = co.phone(chef);
        office = co.signIn(co.gerant);
        site = co.signIn(chef);
    }

    @Test
    void anExpense_saysItsSentence_untilItIsCancelled() {
        UUID paid = movement("POSTED"), entry = entry("CASH", "movement_id", paid), waiting = entry("CASH", "movement_id", movement("DRAFT"));
        assertThat(used(entry)).isEqualTo("Votre saisie a servi : la dépense est comptée.");
        assertThat(used(waiting)).as("not paid yet: nothing is said").isNull();
        assertThat(this.<String>web(site, entry, "used")).isEqualTo("Votre saisie a servi : la dépense est comptée.");
        assertThat(ok(co.get(site, "/api/field-entries/" + entry))).as("no amount in the sentence").doesNotContain("45 TND");
        co.id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, project_id, label, status, created_by, posted_at, reverses_id) values (?, 'IN', 45, 'TND', current_date, ?, ?, 'Annulation', 'POSTED', ?, now(), ?) returning id",
                co.org, co.bank, co.site, co.gerant, paid);
        assertThat(used(entry)).as("the sentence is read, never kept").isNull();
    }

    @Test
    void aDelivery_andAProblem_sayWhatTheyWereGoodFor() {
        UUID supplier = co.id("insert into party (org_id, type, name) values (?, 'SUPPLIER', 'Fournisseur A') returning id", co.org);
        UUID store = co.id("insert into stock_location (org_id, project_id, type, name, created_by) values (?, ?, 'SITE', 'Dépôt A', ?) returning id", co.org, co.site, co.gerant);
        UUID bl = co.id("insert into bon_livraison (org_id, project_id, supplier_party_id, location_id, reference, received_at, status, created_by) values (?, ?, ?, ?, 'BL-1', now(), 'DRAFT', ?) returning id", co.org, co.site, supplier, store, co.gerant);
        UUID entry = entry("RECEPTION", "bl_id", bl);
        assertThat(used(entry)).isNull();
        UUID invoice = co.id("insert into facture (org_id, project_id, supplier_party_id, bl_id, reference, invoice_date, status, amount_ht, amount_tva, amount_ttc, created_by) values (?, ?, ?, ?, 'F-1', current_date, 'DRAFT', 100, 19, 119, ?) returning id",
                co.org, co.site, supplier, bl, co.gerant);
        assertThat(used(entry)).as("a draft is not validated").isNull();
        jdbc.update("update facture set status = 'VALIDATED' where id = ?", invoice);
        assertThat(used(entry)).isEqualTo("Votre saisie a servi : la facture de cette livraison est validée.");

        UUID problem = UUID.randomUUID();
        ok(app("POST", "/api/mobile/entries", "{\"entries\":[{\"id\":\"" + problem + "\",\"projectId\":\"" + co.site + "\",\"capturedAt\":\"" + java.time.Instant.now() + "\",\"kind\":\"PROBLEM\",\"category\":\"METEO\"}]}"));
        assertThat(used(problem)).isNull();
        jdbc.update("update ticket set status = 'CLOSED', closed_at = now(), closed_by = ? where id = (select ticket_id from site_problem where id = ?)", co.gerant, problem);
        assertThat(used(problem)).isEqualTo("Votre message a servi : le souci est réglé.");
    }

    /** SR1: the company decides. The office always reads the name; the person who sent it never finds it by another door. */
    @Test
    void theName_isSaidToTheSite_onlyIfTheCompanyAgrees() {
        UUID entry = entry("CASH", "movement_id", movement("POSTED"));
        assertThat(this.<String>phone(entry, "decidedBy")).isEqualTo("Gérant Exemple");
        assertThat(this.<String>web(site, entry, "decidedByName")).isEqualTo("Gérant Exemple");

        assertThat(co.put(site, "/api/phones/names", "{\"sayWho\":false}").statusCode()).isEqualTo(403);
        assertThat(JsonPath.<Boolean>read(ok(co.put(office, "/api/phones/names", "{\"sayWho\":false}")), "$.sayWho")).isFalse();
        assertThat(this.<String>phone(entry, "decidedBy")).isEqualTo("Le bureau");
        assertThat(this.<String>web(site, entry, "decidedByName")).isEqualTo("Le bureau");
        assertThat(ok(co.get(site, "/api/field-entries"))).doesNotContain("Gérant Exemple");
        String history = ok(co.get(site, "/api/history/SITE_ENTRY?id=" + entry));
        assertThat(history).doesNotContain("Gérant Exemple");
        assertThat(this.<String>web(office, entry, "decidedByName")).isEqualTo("Gérant Exemple");

        TestCompany other = new TestCompany(jdbc, encoder, port);
        assertThat(JsonPath.<Boolean>read(ok(other.get(other.signIn(other.gerant), "/api/phones")), "$.sayWho")).as("a setting of one company").isTrue();
    }

    // ── helpers ──

    private java.net.http.HttpResponse<String> app(String method, String path, String body) { return co.phone(token, method, path, body); }

    private <T> T phone(UUID entry, String field) { return JsonPath.<List<T>>read(ok(app("GET", "/api/mobile/entries", null)), "$.items[?(@.id == '" + entry + "')]." + field).getFirst(); }

    private String used(UUID entry) { return this.<String>phone(entry, "used"); }

    private <T> T web(String session, UUID entry, String field) { return JsonPath.read(ok(co.get(session, "/api/field-entries/" + entry)), "$.entry." + field); }

    private UUID movement(String status) {
        return co.id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, project_id, label, status, created_by, posted_at) values (?, 'OUT', 45, 'TND', current_date, ?, ?, 'Achat', ?, ?, case when ? = 'POSTED' then now() end) returning id",
                co.org, co.bank, co.site, status, co.gerant, status);
    }

    private UUID entry(String kind, String column, UUID record) {
        return co.id("insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, note, status, decided_by, decided_at, " + column + ") values (gen_random_uuid(), ?, ?, ?, 'mobile', ?, now() - interval '1 day', 'Essai', 'ACCEPTED', ?, now(), ?) returning id",
                co.org, co.site, kind, chef, co.gerant, record);
    }
}
