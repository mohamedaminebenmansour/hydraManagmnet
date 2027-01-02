package tn.hydra.evidence;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.annotation.DirtiesContext;
import tn.hydra.support.TestCompany;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.refused;

/** T452 (docs/modules/cash/voir-la-preuve.md): each line of money opens its paper, or says that there is none. Invented data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@DirtiesContext
class MoneyEvidenceTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany c;
    private String gerant;
    private UUID folder;

    @BeforeEach
    void company() {
        c = new TestCompany(jdbc, encoder, port);
        gerant = c.signIn(c.gerant);
        folder = c.id("insert into doc_folder (project_id, name) values (?, 'Papiers') returning id", c.site);
    }

    /** VP1, VP2: the invoice opens its paper, also from « À payer »; without one, the words say so. */
    @Test
    void anInvoice_opensItsPaper_orSaysThereIsNone() {
        UUID with = invoice("FA-5"), without = invoice("FA-6"), doc = paper("fa-5.pdf", "application/pdf");
        jdbc.update("update facture set document_id = ? where id = ?", doc, with);
        String said = ask(gerant, "invoices", with, without);
        assertThat(one(said, with, "papers")).isEqualTo(1);
        assertThat(one(said, with, "missing")).isNull();
        assertThat(JsonPath.<List<String>>read(said, "$[?(@.key == '" + with + "')].items[0].files[0].url")).containsExactly("/api/evidence/invoices/" + with + "/" + doc);
        assertThat(one(said, without, "papers")).isEqualTo(0);
        assertThat(one(said, without, "missing")).isEqualTo("la facture est saisie sans son papier");
        refused(c.get(gerant, "/api/evidence/invoices/" + without + "/" + doc), 404, "FILE_NOT_FOUND");      // VP4: this paper is not behind this line
    }

    /** VP2, VP3: money sent to a box is proved by who received it; money of the client by the paper joined to it. */
    @Test
    void anOperation_saysWhoReceivedIt_orOpensItsPaper() {
        UUID chef = c.member("CHEF_CHANTIER"), box = c.id("insert into cash_pot (org_id, type, project_id, name, holder_id) values (?, 'PROJECT', ?, 'Caisse PRJ-A', ?) returning id", c.org, c.site, chef);
        UUID sent = c.id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, to_pot_id, money_kind, label, status, created_by) values (?, 'TRANSFER', 600, 'TND', current_date, ?, ?, 'INTERNAL', 'Fonds de caisse', 'IN_TRANSIT', ?) returning id",
                c.org, c.bank, box, c.gerant);
        assertThat((String) one(ask(gerant, "operations", sent), sent, "missing")).contains("personne n'a encore dit");
        ok(c.post(c.signIn(chef), "/api/my-cash-boxes/" + box + "/arrivals/" + sent + "/receive", "{\"receivedAmount\":600}"));
        String said = ask(gerant, "operations", sent);
        assertThat((String) one(said, sent, "missing")).contains("l'a confirmé");
        assertThat(JsonPath.<List<String>>read(said, "$[0].items[*].what")).containsExactly("Argent reçu dans la caisse");

        UUID in = c.id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, to_pot_id, project_id, label, status, document_id, created_by) values (?, 'IN', 10000, 'TND', current_date, ?, ?, 'Virement', 'POSTED', ?, ?) returning id",
                c.org, c.bank, c.site, paper("avis.png", "image/png"), c.gerant);
        assertThat(one(ask(gerant, "operations", in), in, "papers")).isEqualTo(1);
    }

    /** VP1: the décompte is proved by the attachement that the client signed. Finance opens it without the right to the folder. */
    @Test
    void aDecompte_opensTheAttachementSigned() {
        UUID client = c.id("insert into party (org_id, type, name) values (?, 'OTHER', 'MO-A') returning id", c.org);
        UUID market = c.id("insert into mkt_market (org_id, project_id, party_id, reference, signed_on, created_by) values (?, ?, ?, 'M-1', current_date - 90, ?) returning id", c.org, c.site, client, c.gerant);
        UUID bill = c.id("insert into mkt_decompte (org_id, market_id, number, period_end, status, works_ht, previous_ht, period_ht, vat, retention, advance_repaid, rs, vat_withheld, net, issued_by, issued_at, created_by) "
                + "values (?, ?, 1, current_date - 30, 'ISSUED', 100, 0, 100, 0, 0, 0, 0, 0, 100, ?, now(), ?) returning id", c.org, market, c.gerant, c.gerant);
        assertThat((String) one(ask(gerant, "bills", bill), bill, "missing")).contains("n'est pas saisi");
        UUID doc = paper("attachement.png", "image/png");
        jdbc.update("insert into mkt_signed (org_id, decompte_id, signed_on, signatory, document_id, created_by) values (?, ?, current_date - 30, 'Le maître d''ouvrage', ?, ?)", c.org, bill, doc, c.gerant);
        String finance = c.signIn(c.member("FINANCE"));
        assertThat(JsonPath.<List<String>>read(ask(finance, "bills", bill), "$[0].items[0].files[*].url")).containsExactly("/api/evidence/bills/" + bill + "/" + doc);
    }

    /** VP4: what a person does not read is not in the answer; another company and a role without money see nothing. */
    @Test
    void aStrangerAndARoleWithoutMoney_seeNothing() {
        UUID invoice = invoice("FA-5"), doc = paper("fa-5.pdf", "application/pdf");
        jdbc.update("update facture set document_id = ? where id = ?", doc, invoice);
        TestCompany stranger = new TestCompany(jdbc, encoder, port);
        String his = stranger.signIn(stranger.gerant);
        assertThat(ok(stranger.get(his, "/api/evidence/invoices?ids=" + invoice))).isEqualTo("[]");
        refused(stranger.get(his, "/api/evidence/invoices/" + invoice + "/" + doc), 404, "FILE_NOT_FOUND");
        assertThat(c.get(c.signIn(c.member("CHEF_CHANTIER")), "/api/evidence/invoices?ids=" + invoice).body()).doesNotContain(doc.toString());
        assertThat(c.get(c.signIn(c.member("MAGASIN")), "/api/evidence/invoices?ids=" + invoice).statusCode()).isEqualTo(403);
    }

    private String ask(String who, String kind, UUID... ids) { return ok(c.get(who, "/api/evidence/" + kind + "?ids=" + String.join(",", java.util.Arrays.stream(ids).map(UUID::toString).toList()))); }

    private static Object one(String json, UUID line, String field) { return JsonPath.<List<Object>>read(json, "$[?(@.key == '" + line + "')]." + field).get(0); }

    private UUID invoice(String number) {
        return c.id("insert into facture (org_id, project_id, supplier_party_id, reference, amount_ht, amount_tva, amount_ttc, created_by) values (?, ?, ?, ?, 100, 19, 119, ?) returning id", c.org, c.site, c.supplier, number, c.gerant);
    }

    private UUID paper(String name, String mime) {
        UUID doc = c.id("insert into document (org_id, folder_id, title, doc_type, current_rev, status, created_by) values (?, ?, ?, 'AUTRE', 'A', 'APPROVED', ?) returning id", c.org, folder, name, c.gerant);
        jdbc.update("insert into document_revision (document_id, rev_label, file_name, storage_key, mime_type, size_bytes, checksum_sha256, created_by) values (?, 'A', ?, ?, ?, 1, ?, ?)", doc, name, "t/" + doc, mime, "0".repeat(64), c.gerant);
        return doc;
    }
}
