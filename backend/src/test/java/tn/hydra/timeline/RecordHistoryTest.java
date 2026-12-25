package tn.hydra.timeline;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import tn.hydra.support.TestCompany;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.withoutMarks;

/** T83 (docs/modules/platform/historique.md): « Historique » through the real server and database, rules HI1 to HI6. Fake data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = "hydra.jobs=false")
class RecordHistoryTest {

    @Value("${local.server.port}") private int port;
    @Autowired @Qualifier("system") private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private String gerant;

    @BeforeEach
    void setUp() {
        co = new TestCompany(jdbc, encoder, port);
        gerant = co.signIn(co.gerant);
    }

    private static String path(RecordKind kind, UUID id) {
        return "/api/history/" + kind + "?id=" + id;
    }

    private String history(String session, RecordKind kind, UUID id) {
        return ok(co.get(session, path(kind, id)));
    }

    private UUID invoice() {
        return co.id("insert into facture (org_id, project_id, supplier_party_id, status, reference, invoice_date, amount_ttc, created_by) values (?, ?, ?, 'DRAFT', 'FA-1', '2026-12-01', 1190, ?) returning id",
                co.org, co.site, co.supplier, co.gerant);
    }

    private UUID item(String name) {
        return co.id("insert into stock_item (org_id, name, uom, created_by) values (?, ?, 'sac', ?) returning id", co.org, name, co.gerant);
    }

    // ── what is shown ───────────────────────────────────────────────────────────────────────────────────────────

    @Test
    void oneSave_isOneEntry_inFrench_withNames() {
        UUID facture = invoice(), ciment = item("Ciment");
        jdbc.update("""
                with head as (update facture set due_date = '2027-01-15', amount_ttc = 1250.5 where id = ?)
                insert into facture_line (org_id, facture_id, item_id, description, qty, uom, unit_price, line_ht, created_by) values (?, ?, ?, 'Ciment', 10, 'sac', 12.5, 125, ?)
                """, facture, co.org, facture, ciment, co.gerant);

        String h = history(gerant, RecordKind.INVOICE, facture);
        assertThat(JsonPath.<List<?>>read(h, "$.saves")).hasSize(2);
        assertThat(JsonPath.<List<String>>read(h, "$.saves[0].items[*].target")).containsExactlyInAnyOrder("Facture", "Ligne : Ciment");
        assertThat(JsonPath.<List<String>>read(h, "$.saves[0].items[?(@.target=='Facture')].changes[*].field")).containsExactlyInAnyOrder("Échéance", "Montant TTC");
        assertThat(JsonPath.<List<String>>read(h, "$.saves[0].items[*].changes[?(@.field=='Échéance')].after")).containsExactly("15/01/2027");
        assertThat(JsonPath.<List<String>>read(h, "$.saves[0].items[*].changes[?(@.field=='Montant TTC')].before").getFirst()).matches("1.190,000 TND");
        assertThat(JsonPath.<List<String>>read(h, "$.saves[1].items[0].changes[?(@.field=='Fournisseur')].after")).containsExactly("Fournisseur ST-1");
        assertThat(JsonPath.<List<String>>read(h, "$.saves[1].items[0].changes[?(@.field=='Statut')].after")).containsExactly("À valider");
        assertThat(h).doesNotContain(facture.toString(), ciment.toString(), co.org.toString(), "facture_id");
    }

    @Test
    void aDeletedLine_staysInTheHistory_withItsName_alsoForItsEarlierChanges() {
        UUID facture = invoice(), ciment = item("Ciment");
        UUID line = co.id("insert into facture_line (org_id, facture_id, item_id, description, qty, uom, created_by) values (?, ?, ?, 'x', 10, 'sac', ?) returning id", co.org, facture, ciment, co.gerant);
        jdbc.update("update facture_line set qty = 12 where id = ?", line);
        jdbc.update("delete from facture_line where id = ?", line);
        String h = history(gerant, RecordKind.INVOICE, facture);
        assertThat(JsonPath.<List<String>>read(h, "$.saves[0,1,2].items[0].action")).containsExactly("Suppression", "Modification", "Création");
        assertThat(JsonPath.<List<String>>read(h, "$.saves[0,1,2].items[0].target")).containsOnly("Ligne : Ciment");
        assertThat(JsonPath.<String>read(h, "$.saves[1].items[0].changes[0].before")).isEqualTo("10");
    }

    @Test
    void theLinesOfTheLines_areRead_too() {
        UUID contract = co.id("insert into sub_contract (org_id, reference, title, project_id, party_id, created_by) values (?, 'C-1', 'Pose', ?, ?, ?) returning id", co.org, co.site, co.supplier, co.gerant);
        UUID line = co.id("insert into sub_contract_line (org_id, contract_id, position, code, designation, unit, quantity, unit_price, created_by) values (?, ?, 1, '1.1', 'Pose PVC', 'ml', 100, 5, ?) returning id",
                co.org, contract, co.gerant);
        UUID attachment = co.id("insert into sub_attachment (org_id, contract_id, number, period_end, created_by) values (?, ?, 1, current_date, ?) returning id", co.org, contract, co.gerant);
        jdbc.update("insert into sub_attachment_line (org_id, attachment_id, contract_line_id, quantity) values (?, ?, ?, 40)", co.org, attachment, line);
        assertThat(JsonPath.<List<String>>read(history(gerant, RecordKind.CONTRACT, contract), "$.saves[*].items[*].target"))
                .containsExactly("Quantité faite : 1.1 Pose PVC", "Attachement : 1", "Ligne : Pose PVC", "Contrat");
    }

    @Test
    void aMemberWhoseRoleChanges_isNamed() {
        UUID person = co.member("CONDUCTEUR");
        ok(co.put(gerant, "/api/projects/" + co.site + "/members/" + person, "{\"projectRole\":\"ENGINEER\"}"));
        String h = history(gerant, RecordKind.PROJECT, co.site);
        assertThat(JsonPath.<String>read(h, "$.saves[0].items[0].target")).isEqualTo("Équipe : MO-A");
        assertThat(JsonPath.<String>read(h, "$.saves[0].items[0].changes[0].after")).isEqualTo("Ingénieur");
    }

    @Test
    void twentySavesAtATime_andThirtyLinesOfASave() {
        UUID facture = invoice();
        for (int i = 1; i <= 21; i++) jdbc.update("update facture set notes = ? where id = ?", "Note " + i, facture);
        jdbc.update("insert into facture_line (org_id, facture_id, description, qty, uom, created_by) select ?, ?, 'L' || g, 1, 'u', ? from generate_series(1, 40) g", co.org, facture, co.gerant);
        String first = history(gerant, RecordKind.INVOICE, facture);
        assertThat(JsonPath.<List<?>>read(first, "$.saves")).hasSize(20);
        assertThat(JsonPath.<Boolean>read(first, "$.hasMore")).isTrue();
        assertThat(JsonPath.<List<?>>read(first, "$.saves[0].items")).hasSize(30);
        assertThat(JsonPath.<Integer>read(first, "$.saves[0].more")).isEqualTo(10);
        String second = ok(co.get(gerant, path(RecordKind.INVOICE, facture) + "&page=1"));
        assertThat(JsonPath.<List<?>>read(second, "$.saves")).hasSize(3);
        assertThat(JsonPath.<Boolean>read(second, "$.hasMore")).isFalse();
    }

    // ── who may read ────────────────────────────────────────────────────────────────────────────────────────────

    /** Every kind: refused without the right, « introuvable » in another company, and the gérant reads it. */
    @Test
    void everyKind_isRefusedWithoutTheRight_andNeverCrossesTheCompany() {
        String stranger = co.signIn(co.stranger());
        TestCompany other = new TestCompany(jdbc, encoder, port);
        String otherGerant = other.signIn(other.gerant);
        UUID project = co.site, invoice = invoice(), item = item("Sable");
        for (RecordKind kind : RecordKind.values()) {
            assertThat(co.get(stranger, path(kind, project)).statusCode()).as(kind + " without the right").isEqualTo(403);
        }
        record Case(RecordKind kind, UUID id) { }
        for (Case c : List.of(new Case(RecordKind.PROJECT, project), new Case(RecordKind.INVOICE, invoice), new Case(RecordKind.ITEM, item), new Case(RecordKind.PARTY, co.supplier),
                new Case(RecordKind.BOX, co.bank), new Case(RecordKind.USER, co.gerant),
                new Case(RecordKind.OPERATION, co.id("select id from cash_movement where org_id = ?", co.org)))) {
            assertThat(JsonPath.<List<?>>read(history(gerant, c.kind(), c.id()), "$.saves")).as(c.kind().name()).isNotEmpty();
            assertThat(other.get(otherGerant, path(c.kind(), c.id())).statusCode()).as(c.kind() + " of another company").isEqualTo(404);
        }
        assertThat(co.get("", path(RecordKind.PROJECT, project)).statusCode()).isIn(401, 403);
        assertThat(co.get(gerant, "/api/history/INVOICE").statusCode()).isEqualTo(404);
        assertThat(co.get(gerant, "/api/history/NOTHING?id=" + project).statusCode()).isEqualTo(400);
    }

    /** The company has no id: each one reads its own only. */
    @Test
    void theCompany_readsItsOwnSettingsOnly() {
        jdbc.update("insert into company_profile (org_id, raison_sociale, rib) values (?, 'SOC-A', '01234567890123456789') on conflict (org_id) do update set raison_sociale = 'SOC-A'", co.org);
        TestCompany other = new TestCompany(jdbc, encoder, port);
        assertThat(ok(co.get(gerant, "/api/history/COMPANY"))).contains("Raison sociale");
        assertThat(ok(other.get(other.signIn(other.gerant), "/api/history/COMPANY"))).doesNotContain("SOC-A");
    }

    @Test
    void aBankAccount_isNotReadBySomeoneOfAChantierOnly() {
        assertThat(co.get(co.signIn(co.member("CONDUCTEUR")), path(RecordKind.BOX, co.bank)).statusCode()).isIn(403, 404);
    }

    /** HI2: the price of a delivery is not on its page; its history shows it only to who may see the purchases. The RIB keeps four figures. */
    @Test
    void whatThePageHides_theHistoryHides() {
        UUID place = co.id("insert into stock_location (org_id, type, name, created_by) values (?, 'CENTRAL', 'Dépôt', ?) returning id", co.org, co.gerant);
        UUID delivery = co.id("insert into bon_livraison (org_id, project_id, supplier_party_id, status, reference, received_at, location_id, created_by) values (?, ?, ?, 'DRAFT', 'BL-1', now(), ?, ?) returning id",
                co.org, co.site, co.supplier, place, co.gerant);
        jdbc.update("insert into bon_livraison_line (org_id, bon_livraison_id, item_id, qty_received, uom, unit_price, created_by) values (?, ?, ?, 5, 'sac', 77.7, ?)", co.org, delivery, item("Gravier"), co.gerant);
        UUID keeper = co.stranger();
        UUID role = co.id("insert into role (org_id, code, label, scope_type) values (?, 'MAG', 'Magasinier', 'ALL') returning id", co.org);
        jdbc.update("insert into role_permission (role_id, permission_id) values (?, 'STOCK_VIEW'), (?, 'PARTY_ADMIN'), (?, 'INVOICE_WRITE')", role, role, role);
        jdbc.update("insert into user_role (user_id, role_id) values (?, ?)", keeper, role);
        String session = co.signIn(keeper);
        assertThat(history(gerant, RecordKind.RECEIPT, delivery)).contains("Prix unitaire", "77,700 TND");
        assertThat(history(session, RecordKind.RECEIPT, delivery)).contains("Quantité acceptée").doesNotContain("Prix unitaire", "77,7");

        jdbc.update("insert into party_rib (org_id, party_id, rib, status, proposed_by) values (?, ?, '01234567890123456789', 'PROPOSED', ?)", co.org, co.supplier, co.gerant);
        assertThat(history(gerant, RecordKind.PARTY, co.supplier)).contains("01234567890123456789");
        assertThat(withoutMarks(history(session, RecordKind.PARTY, co.supplier))).contains("Fournisseur ST-1").doesNotContain("6789");
    }

    @Test
    void aRightGivenToARole_isNamedInFrench() {
        ok(co.post(gerant, "/api/roles", "{\"label\":\"Magasinier\",\"permissionCodes\":[\"STOCK_VIEW\"]}"));
        String h = history(gerant, RecordKind.ROLE, co.id("select id from role where org_id = ? and label = 'Magasinier'", co.org));
        assertThat(JsonPath.<List<?>>read(h, "$.saves")).hasSize(1);
        assertThat(JsonPath.<List<String>>read(h, "$.saves[0].items[*].target")).hasSize(2).contains("Rôle").anyMatch(t -> t.startsWith("Droit : "));
        assertThat(h).doesNotContain("STOCK_VIEW");
    }
}
