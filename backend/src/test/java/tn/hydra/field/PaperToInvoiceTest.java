package tn.hydra.field;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import tn.hydra.support.TestCompany;

import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static tn.hydra.support.TestCompany.ok;
import static tn.hydra.support.TestCompany.refused;
import static tn.hydra.support.TestCompany.withoutMarks;

/** T148 (docs/modules/field/papiers.md PA1 to PA8): a photographed paper becomes an invoice, a receipt or a refusal, through the real server. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PaperToInvoiceTest {

    private static final String ENTRIES = "/api/field-entries";

    @Value("${local.server.port}") private int port;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PasswordEncoder encoder;

    private TestCompany co;
    private String finance;

    @BeforeEach
    void company() {
        co = new TestCompany(jdbc, encoder, port);
        jdbc.update("update project set kind = 'CHANTIER' where id = ?", co.site);
        finance = co.signIn(co.member("FINANCE"));
    }

    @Test
    void thePhotoBecomesADraftInvoice_andItsAuthorSeesWhichOne_withoutAnyAmount() {
        String hse = co.signIn(co.member("HSE"));
        UUID paper = paper(hse, "INVOICE");
        assertThat(count("facture where org_id = ?")).as("handing in creates no debt").isZero();
        assertThat(count("stock_move where org_id = ?")).isZero();
        assertThat(count("cash_movement where movement_type = 'OUT' and org_id = ?")).isZero();
        assertThat(ok(co.get(finance, "/api/my-actions"))).contains(paper.toString());

        String done = ok(accept(finance, paper, invoice("FA-77")));
        UUID facture = UUID.fromString(JsonPath.read(done, "$.entry.factureId"));
        assertThat(co.text("select status from facture where id = ?", facture)).isEqualTo("DRAFT");
        assertThat(co.id("select document_id from facture where id = ?", facture)).as("the photo is the proof of the invoice")
                .isEqualTo(co.id("select document_id from site_media where entry_id = ?", paper));
        assertThat(co.text("select doc_type from document where id = (select document_id from facture where id = ?)", facture)).isEqualTo("FACTURE");

        String seen = ok(co.get(hse, ENTRIES + "/" + paper));
        assertThat((String) JsonPath.read(seen, "$.entry.resultRef")).isEqualTo("FA-77");
        assertThat(withoutMarks(seen)).as("no amount for who has no right on the money").doesNotContain("357").doesNotContain("300");
        assertThat(co.get(hse, "/api/factures/" + facture).statusCode()).isEqualTo(403);
        refused(accept(finance, paper, invoice("FA-78")), 409, "ENTRY_DECIDED");
        assertThat((String) JsonPath.read(ok(co.get(finance, ENTRIES + "/of-invoice/" + facture)), "$[0].entryId")).isEqualTo(paper.toString());
        assertThat(co.get(hse, ENTRIES + "/of-invoice/" + facture).statusCode()).isEqualTo(403);
        TestCompany other = new TestCompany(jdbc, encoder, port);
        assertThat(co.get(other.signIn(other.gerant), ENTRIES + "/of-invoice/" + facture).statusCode()).isEqualTo(404);
    }

    @Test
    void anInvoiceIsNeverOnlyFiled_andAnotherPaperIs() {
        String hse = co.signIn(co.member("HSE"));
        refused(accept(finance, paper(hse, "INVOICE"), "{}"), 400, "PAPER_INVOICE_REQUIRED");
        refused(accept(co.signIn(co.gerant), paper(hse, "DELIVERY"), "{}"), 400, "PAPER_DELIVERY_REQUIRED");
        UUID other = paper(hse, "OTHER");
        assertThat((String) JsonPath.read(ok(accept(finance, other, "{}")), "$.entry.status")).isEqualTo("ACCEPTED");
        refused(co.postEntry(hse, entry(UUID.randomUUID(), co.site, "PAPER", "OTHER"), null), 400, "PAPER_PHOTO");
        refused(co.postEntry(hse, entry(UUID.randomUUID(), co.site, "PAPER", "SALARY"), photo()), 400, "PAPER_KIND");
    }

    @Test
    void theSameInvoiceTwice_isRefused_thenJoined() {
        String hse = co.signIn(co.member("HSE"));
        UUID first = paper(hse, "INVOICE"), second = paper(hse, "INVOICE");
        String facture = JsonPath.read(ok(accept(finance, first, invoice("FA-310"))), "$.entry.factureId");
        HttpResponse<String> again = accept(finance, second, invoice("fa 310"));
        refused(again, 409, "FACTURE_DUPLICATE");
        assertThat((String) JsonPath.read(again.body(), "$.existingId")).isEqualTo(facture);
        assertThat(status(second)).as("all or nothing").isEqualTo("PENDING");

        assertThat(ok(co.get(finance, ENTRIES + "/" + second + "/options"))).contains(facture);
        ok(accept(finance, second, "{\"paper\":{\"factureId\":\"" + facture + "\"}}"));
        assertThat(count("facture where org_id = ?")).isEqualTo(1);
        assertThat(co.id("select document_id from facture where id = ?::uuid", facture)).as("the first proof stays")
                .isEqualTo(co.id("select document_id from site_media where entry_id = ?", first));
    }

    @Test
    void aCancelledInvoice_givesThePaperBack() {
        UUID paper = paper(co.signIn(co.member("QA")), "INVOICE");
        String wrong = JsonPath.read(ok(accept(finance, paper, invoice("FA-1"))), "$.entry.factureId");
        ok(co.post(finance, "/api/factures/" + wrong + "/cancel", "{\"reason\":\"Erreur de saisie\"}"));
        assertThat(status(paper)).isEqualTo("PENDING");
        assertThat(ok(co.get(finance, "/api/my-actions"))).contains(paper.toString());
        refused(accept(finance, paper, "{\"paper\":{\"factureId\":\"" + wrong + "\"}}"), 409, "FACTURE_CANCELLED");
        String good = JsonPath.read(ok(accept(finance, paper, invoice("FA-1"))), "$.entry.factureId");
        assertThat(good).isNotEqualTo(wrong);
        assertThatThrownBy(() -> jdbc.update("update site_entry set status = 'PENDING', decided_by = null, decided_at = null, facture_id = null where id = ?", paper))
                .as("only a cancelled invoice opens the paper again").hasMessageContaining("SITE_ENTRY_FROZEN");
    }

    @Test
    void theWrongKind_goesToTheRightPerson() {
        UUID paper = paper(co.signIn(co.member("DOC_CTRL")), "OTHER");
        String conducteur = co.signIn(co.member("CONDUCTEUR"));
        refused(co.post(conducteur, ENTRIES + "/" + paper + "/paper-kind", "{\"kind\":\"TAX\"}"), 400, "PAPER_KIND");
        ok(co.post(conducteur, ENTRIES + "/" + paper + "/paper-kind", "{\"kind\":\"INVOICE\"}"));
        refused(co.get(conducteur, ENTRIES + "/" + paper), 404, "ENTRY_NOT_FOUND");
        assertThat(ok(co.get(conducteur, "/api/my-actions"))).doesNotContain(paper.toString());
        assertThat(ok(co.get(finance, "/api/my-actions"))).contains(paper.toString());
        assertThat(co.events(paper)).contains("SITE_PAPER_CHANGED");
    }

    @Test
    void aDeliveryPaper_becomesTheReceipt_orJoinsIt() {
        String buyer = co.signIn(co.member("ACHAT")), hse = co.signIn(co.member("HSE"));
        UUID item = co.id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'T1', 'Tube', 'ML', ?) returning id", co.org, co.gerant);
        UUID place = co.id("insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt', ?) returning id", co.org, co.site, co.gerant);
        UUID paper = paper(hse, "DELIVERY"), copy = paper(hse, "DELIVERY");
        assertThat(accept(finance, paper, "{}").statusCode()).as("finance does not receive goods").isEqualTo(403);
        String done = ok(accept(buyer, paper, "{\"reception\":{\"locationId\":\"" + place + "\",\"lines\":[{\"itemId\":\"" + item + "\",\"quantity\":12,\"uom\":\"ML\"}]}}"));
        String bl = JsonPath.read(done, "$.entry.blId");
        assertThat(count("stock_move where org_id = ?")).isEqualTo(1);
        ok(accept(buyer, copy, "{\"paper\":{\"blId\":\"" + bl + "\"}}"));
        assertThat(count("stock_move where org_id = ?")).as("a copy moves nothing").isEqualTo(1);
        ok(co.post(co.signIn(co.gerant), "/api/bons-livraison/" + bl + "/cancel", "{\"reason\":\"Erreur de quantité\"}"));
        assertThat(List.of(status(paper), status(copy))).containsOnly("PENDING");
    }

    @Test
    void atTheSameMoment_oneInvoice_andSentTenTimes_onePaper() {
        String hse = co.signIn(co.member("HSE")), gerant = co.signIn(co.gerant);
        UUID id = UUID.randomUUID();
        byte[] photo = photo();
        List<CompletableFuture<Integer>> sent = IntStream.range(0, 10).mapToObj(i -> CompletableFuture.supplyAsync(() -> co.postEntry(hse, entry(id, co.site, "PAPER", "INVOICE"), photo).statusCode())).toList();
        assertThat(sent.stream().map(CompletableFuture::join)).containsOnly(201);
        assertThat(count("site_entry where org_id = ?")).isEqualTo(1);
        assertThat(count("site_media where org_id = ?")).isEqualTo(1);
        List<CompletableFuture<Integer>> two = List.of(finance, gerant).stream().map(s -> CompletableFuture.supplyAsync(() -> accept(s, id, invoice("FA-" + UUID.randomUUID())).statusCode())).toList();
        assertThat(two.stream().map(CompletableFuture::join)).containsExactlyInAnyOrder(200, 409);
        assertThat(count("facture where org_id = ?")).isEqualTo(1);
    }

    @Test
    void whoMayHandIn_andOnlyAPaper() {
        for (String role : List.of("QA", "HSE", "DOC_CTRL", "DIRECTION", "FINANCE", "ACHAT", "BUREAU", "INGENIEUR", "CHEF_CHANTIER", "MAGASIN", "METREUR", "CONDUCTEUR", "CHEF_PROJET")) {
            String who = co.signIn(co.member(role));
            assertThat(ok(co.get(who, ENTRIES + "/projects?paper=true"))).as(role).contains(co.site.toString());
            assertThat(co.postEntry(who, entry(UUID.randomUUID(), co.site, "PAPER", "OTHER"), photo()).statusCode()).as(role).isEqualTo(201);
        }
        for (String role : List.of("SOUS_TRAITANT", "COMPTABLE_EXT")) {
            assertThat(co.postEntry(co.signIn(co.member(role)), entry(UUID.randomUUID(), co.site, "PAPER", "OTHER"), photo()).statusCode()).as(role).isEqualTo(403);
        }
        String hse = co.signIn(co.member("HSE"));
        assertThat(co.postEntry(hse, entry(UUID.randomUUID(), co.site, "CASH", null), photo()).statusCode()).as("a paper, not a ticket").isEqualTo(403);
        UUID mine = paper(hse, "INVOICE");
        assertThat(accept(hse, mine, invoice("FA-9")).statusCode()).isEqualTo(403);
        assertThat(co.get(co.signIn(co.member("QA")), ENTRIES + "/" + mine).statusCode()).as("the paper of another person").isEqualTo(404);

        UUID elsewhere = co.id("insert into project (org_id, name, kind, created_by) values (?, 'PRJ-B', 'CHANTIER', ?) returning id", co.org, co.gerant);
        refused(co.postEntry(hse, entry(UUID.randomUUID(), elsewhere, "PAPER", "OTHER"), photo()), 404, "PROJECT_NOT_FOUND");
        refused(accept(finance, mine, invoice("FA-9").replace(co.site.toString(), elsewhere.toString())), 409, "PAPER_OTHER_SITE");
        TestCompany other = new TestCompany(jdbc, encoder, port);
        refused(accept(other.signIn(other.gerant), mine, invoice("FA-9")), 404, "ENTRY_NOT_FOUND");
    }

    /** The phone: the new roles may send a paper, and read what it became. */
    @Test
    void thePhoneSendsAPaper_andReadsWhatItBecame() {
        String token = co.phone(co.member("HSE"));
        UUID id = UUID.randomUUID(), file = UUID.randomUUID();
        assertThat((String) JsonPath.read(ok(co.phone(token, "GET", "/api/mobile/start", null)), "$.sites[0].id")).isEqualTo(co.site.toString());
        String body = "{\"phoneClock\":\"" + java.time.Instant.now() + "\",\"entries\":[{\"id\":\"" + id + "\",\"projectId\":\"" + co.site + "\",\"kind\":\"%s\",\"paperKind\":\"INVOICE\",\"capturedAt\":\"" + java.time.Instant.now() + "\",\"files\":1}]}";
        assertThat(ok(co.phone(token, "POST", "/api/mobile/entries", body.formatted("CASH")))).doesNotContain("\"created\"");
        assertThat(ok(co.phone(token, "POST", "/api/mobile/entries", body.formatted("PAPER")))).contains("\"created\"");
        byte[] jpeg = photo();
        assertThat(co.phoneFile(token, file, id, "PHOTO", print(jpeg), jpeg).statusCode()).isEqualTo(201);
        ok(accept(finance, id, invoice("FA-5")));
        assertThat((String) JsonPath.read(ok(co.phone(token, "GET", "/api/mobile/entries", null)), "$.items[0].result")).isEqualTo("Facture FA-5");
    }

    @Test
    void aLinkToADocument_pointsToADocument() {
        for (String table : List.of("bon_livraison", "bordereau_version", "cash_movement_document", "facture", "purchase_order", "stock_move", "stock_move_document")) {
            assertThat(jdbc.queryForObject("select convalidated from pg_constraint where conname = ?", Boolean.class, "fk_" + table + "_document")).as(table).isTrue();
        }
        assertThatThrownBy(() -> jdbc.update("insert into facture (org_id, project_id, document_id, created_by) values (?, ?, ?, ?)", co.org, co.site, UUID.randomUUID(), co.gerant))
                .hasMessageContaining("fk_facture_document");
    }

    // ---- helpers ----

    private UUID paper(String who, String kind) {
        UUID id = UUID.randomUUID();
        assertThat(co.postEntry(who, entry(id, co.site, "PAPER", kind), photo()).statusCode()).isEqualTo(201);
        return id;
    }

    private static String entry(UUID id, UUID site, String kind, String paper) {
        return "{\"id\":\"" + id + "\",\"projectId\":\"" + site + "\",\"kind\":\"" + kind + "\"" + (paper == null ? "" : ",\"paperKind\":\"" + paper + "\"") + "}";
    }

    private String invoice(String number) {
        return "{\"paper\":{\"invoice\":{\"projectId\":\"" + co.site + "\",\"supplierPartyId\":\"" + co.supplier + "\",\"reference\":\"" + number + "\",\"invoiceDate\":\"" + LocalDate.now()
                + "\",\"amountHt\":300,\"amountTva\":57,\"amountTtc\":357,\"lines\":[{\"description\":\"Selon facture\",\"qty\":1,\"uom\":\"forfait\",\"unitPrice\":300}]}}}";
    }

    private HttpResponse<String> accept(String who, UUID paper, String body) { return co.post(who, ENTRIES + "/" + paper + "/accept", body); }

    private String status(UUID paper) { return co.text("select status from site_entry where id = ?", paper); }

    private int count(String from) { return jdbc.queryForObject("select count(*) from " + from, Integer.class, co.org); }

    private static byte[] photo() { return ("\u00ff\u00d8\u00ff\u00e0 papier " + UUID.randomUUID()).getBytes(StandardCharsets.ISO_8859_1); }

    private static String print(byte[] content) {
        try {
            return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(content));
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
