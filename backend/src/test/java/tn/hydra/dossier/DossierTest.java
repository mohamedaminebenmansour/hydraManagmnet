package tn.hydra.dossier;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import tn.hydra.support.TestCompany;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.step;

/** T159 (docs/modules/cash/dossier.md DO1 to DO9), through the page addresses. Invented data only. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class DossierTest {

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private String gerant, finance, hse;
    private UUID paper, invoice, order, payment;

    /** The photo of an invoice sent from the site, made an invoice of an order, validated and paid. */
    @BeforeEach
    void aPaidInvoice() throws Exception {
        co = new TestCompany(jdbc, encoder, port);
        jdbc.update("update project set kind = 'CHANTIER' where id = ?", co.site);
        gerant = co.signIn(co.gerant);
        finance = co.signIn(co.member("FINANCE"));
        hse = co.signIn(co.member("HSE"));
        paper = UUID.randomUUID();
        BufferedImage image = new BufferedImage(60, 80, BufferedImage.TYPE_INT_RGB);
        image.setRGB(5, 5, UUID.randomUUID().hashCode());
        ByteArrayOutputStream photo = new ByteArrayOutputStream();
        ImageIO.write(image, "jpg", photo);
        assertThat(co.postEntry(hse, "{\"id\":\"" + paper + "\",\"projectId\":\"" + co.site + "\",\"kind\":\"PAPER\",\"paperKind\":\"INVOICE\"}", photo.toByteArray()).statusCode()).isEqualTo(201);
        order = co.id("insert into purchase_order (org_id, project_id, supplier_party_id, status, number, created_by) values (?, ?, ?, 'CONFIRMED', 'BC-1', ?) returning id", co.org, co.site, co.supplier, co.gerant);
        String made = ok(co.post(finance, "/api/field-entries/" + paper + "/accept", "{\"paper\":{\"invoice\":{\"projectId\":\"" + co.site + "\",\"supplierPartyId\":\"" + co.supplier
                + "\",\"reference\":\"FA-77\",\"invoiceDate\":\"" + LocalDate.now() + "\",\"amountHt\":1000,\"amountTva\":0,\"amountTtc\":1000,\"lines\":[{\"description\":\"Tubes\",\"qty\":1,\"uom\":\"forfait\",\"unitPrice\":1000}]}}}"));
        invoice = UUID.fromString(JsonPath.read(made, "$.entry.factureId"));
        jdbc.update("update facture set bc_id = ? where id = ?", order, invoice);
        ok(co.post(finance, "/api/factures/" + invoice + "/validate", "{\"reason\":\"Reçu et contrôlé\"}"));
        payment = UUID.fromString(JsonPath.read(ok(co.post(finance, "/api/cash/movements/submit-payment", co.payment("400").replaceFirst("}$", ",\"factureId\":\"" + invoice + "\"}"))), "$.movement.id"));
        for (int i = 0; i < 5 && "DRAFT".equals(co.text("select status from cash_movement where id = ?", payment)); i++) {
            UUID instance = co.instanceOf(payment);
            ok(co.post(gerant, step(instance, co.openStep(instance), "complete"), "{}"));
        }
    }

    private static List<String> titles(String json) { return JsonPath.read(json, "$.steps[*].title"); }

    private String of(String who, String kind, UUID id) { return ok(co.get(who, "/api/dossiers/" + kind + "/" + id)); }

    /** The « Done » of the step: from the payment, the photo of the paper is on the page, with who and when. */
    @Test
    void fromThePayment_toThePhoto_andTheSameStoryFromEveryPage() throws Exception {
        String all = of(gerant, "PAYMENT", payment);
        assertThat(titles(all)).containsExactly("Commande", "Facture photographiée", "Facture", "Paiement");
        assertThat(JsonPath.<List<String>>read(all, "$.steps[1].acts[*].what")).containsExactly("Envoyé du chantier", "Accepté");
        assertThat(JsonPath.<List<String>>read(all, "$.steps[2].acts[*].what")).contains("Saisie", "Validée");
        assertThat(JsonPath.<List<String>>read(all, "$.steps[3].acts[*].what")).contains("Demandé", "Validé");
        assertThat(JsonPath.<String>read(all, "$.steps[1].acts[0].who")).isNotBlank();
        String photo = JsonPath.read(all, "$.steps[1].papers[0].id");
        assertThat(co.get(gerant, "/api/dossiers/PAYMENT/" + payment + "/files/" + photo).statusCode()).isEqualTo(200);
        assertThat(JsonPath.<Boolean>read(all, "$.hidden")).isFalse();
        for (String kind : List.of("INVOICE", "ORDER", "ENTRY")) {
            UUID id = switch (kind) { case "INVOICE" -> invoice; case "ORDER" -> order; default -> paper; };
            assertThat(titles(of(gerant, kind, id))).as(kind).isEqualTo(titles(all));
        }
        byte[] pdf = java.net.http.HttpClient.newHttpClient().send(java.net.http.HttpRequest.newBuilder(java.net.URI.create("http://localhost:" + port + "/api/dossiers/PAYMENT/" + payment + "/pdf"))
                .header("Cookie", gerant).build(), java.net.http.HttpResponse.BodyHandlers.ofByteArray()).body();
        assertThat(JsonPath.<List<String>>read(all, "$.steps[*].papers[*].name")).as("the photo on two steps, then the voucher HYDRA made").hasSize(3).last().asString().endsWith(".pdf");
        assertThat(new PdfReader(pdf).getNumberOfPages()).as("the story, the photo once although two steps carry it, the voucher").isEqualTo(3);
    }

    /** DO3, DO4: a step without the right is absent with its paper; a stranger opens nothing. */
    @Test
    void eachStep_needsItsRight() {
        String buyer = co.signIn(co.member("ACHAT")), seen = of(buyer, "INVOICE", invoice);
        assertThat(titles(seen)).doesNotContain("Paiement").contains("Facture", "Commande");
        assertThat(JsonPath.<Boolean>read(seen, "$.hidden")).isTrue();
        assertThat(co.get(buyer, "/api/dossiers/PAYMENT/" + payment).statusCode()).isEqualTo(404);
        String his = of(hse, "ENTRY", paper);
        assertThat(titles(his)).as("who sent the paper sees his paper, and no amount").containsExactly("Facture photographiée");
        assertThat(TestCompany.withoutMarks(his)).doesNotContain("1000").doesNotContain("400.0");
        assertThat(co.get(co.signIn(co.member("SOUS_TRAITANT")), "/api/dossiers/ENTRY/" + paper).statusCode()).isEqualTo(404);
        UUID other = co.id("insert into document (org_id, folder_id, title, doc_type, status, created_by) select org_id, folder_id, 'Autre', doc_type, status, created_by from document where org_id = ? limit 1 returning id", co.org);
        assertThat(co.get(gerant, "/api/dossiers/PAYMENT/" + payment + "/files/" + other).statusCode()).as("a paper of another story").isEqualTo(404);
        TestCompany them = new TestCompany(jdbc, encoder, port);
        assertThat(them.get(them.signIn(them.gerant), "/api/dossiers/PAYMENT/" + payment).statusCode()).isEqualTo(404);
    }

    /** DO8: the four questions of the month. */
    @Test
    void theMonth_asksFourQuestions() {
        String month = LocalDateTime.now(ZoneId.of("Africa/Tunis")).toLocalDate().toString().substring(0, 7), address = "/api/dossiers/month?month=" + month;
        co.id("insert into cash_movement (org_id, movement_type, money_kind, amount, currency, movement_date, from_pot_id, project_id, status, label, created_by, posted_by, posted_at) values (?, 'OUT', 'REAL', 90, 'TND', current_date, ?, ?, 'POSTED', 'Divers', ?, ?, now()) returning id",
                co.org, co.bank, co.site, co.gerant, co.gerant);
        ok(co.put(gerant, "/api/controls/PAY_CASH", "{\"mode\":\"REASON\",\"fromAmount\":null,\"limit\":3000}"));
        ok(co.post(gerant, "/api/cash/movements/" + payment + "/reverse", "{\"reason\":\"Mauvais fournisseur\"}"));
        String all = ok(co.get(gerant, address));
        assertThat(JsonPath.<List<String>>read(all, "$.lines[?(@.group == 'ALONE')].title")).as("the payment, and the invoice typed and validated by finance").contains("Paiement", "Facture FA-77");
        assertThat(JsonPath.<List<String>>read(all, "$.lines[?(@.group == 'NO_PAPER')].detail")).singleElement().asString().startsWith("Aucun papier, aucune raison");
        assertThat(JsonPath.<List<String>>read(all, "$.lines[?(@.group == 'LIMIT')].title")).isNotEmpty().allMatch(t -> t.startsWith("Contrôle « "));
        assertThat(JsonPath.<List<String>>read(all, "$.lines[?(@.group == 'CORRECTED')].detail")).singleElement().asString().contains("écriture inverse");
        assertThat(JsonPath.<Integer>read(all, "$.payments")).as("a reversed payment is no longer paid").isEqualTo(1);
        assertThat(co.get(gerant, "/api/dossiers/month/export?month=" + month).statusCode()).isEqualTo(200);
        assertThat(co.get(gerant, "/api/dossiers/month?month=x").statusCode()).isEqualTo(400);
        assertThat(co.get(finance, address).statusCode()).as("the list is for who reads the audit").isEqualTo(403);
    }
}
