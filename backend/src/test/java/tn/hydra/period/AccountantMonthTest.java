package tn.hydra.period;

import com.jayway.jsonpath.JsonPath;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tn.hydra.document.service.FileStorage;
import tn.hydra.support.WebCompany;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.assertj.core.api.Assertions.assertThat;

/** T207 (docs/modules/period/mois-du-comptable.md, CP1 to CP7). Invented data only. */
class AccountantMonthTest extends WebCompany {

    @Autowired private FileStorage storage;

    private final String month = today.toString().substring(0, 7);
    private UUID supplier;
    private HttpResponse<byte[]> last;

    @BeforeEach
    void supplier() {
        supplier = party("SUPPLIER", "Fournisseur Été & Fils");
        jdbc.update("update party set tax_id = '0000000/A/B/C/000' where id = ?", supplier);
    }

    @Test
    void theMonth_isInTheFile_withItsPapers_andTheFiguresOfThePages() throws Exception {
        UUID paid = invoice("F-1", 1190, paper("scan.PDF"), "DRAFT"), open = invoice("F-2", 595, null);
        invoice("F-DRAFT", 77, null, "DRAFT");
        jdbc.update("insert into facture_tax (org_id, facture_id, name, family, mode, value, base, amount, sort_order, created_by) values (?, ?, 'TVA, taux normal', 'VAT', 'PERCENT', 19, 1000, 190, 1, ?)", org, paid, gerantId);
        jdbc.update("update facture set status = 'VALIDATED' where id = ?", paid);
        pay(paid, 1190);

        Map<String, byte[]> zip = take(gerant);
        assertThat(last.headers().firstValue("content-disposition").orElse("")).contains("comptable-" + month + "-PROVISOIRE.zip");
        String piece = "pieces/achats/" + today + "_F-1_Fournisseur-Ete-Fils.pdf";
        assertThat(zip.get(piece)).isEqualTo(PHOTO);
        Map<String, List<String>> s = sheets(zip);
        assertThat(s.keySet()).containsExactly("Achats", "TVA des achats", "Ventes (situations)", "Banques", "Caisses", "Retenues à la source", "Reste à payer", "À demander");
        assertThat(line(s, "Achats", "F-1")).contains("0000000/A/B/C/000", "1,000.000|190.000|", "1,190.000", piece);
        assertThat(line(s, "Achats", "Total")).contains("1,785.000");
        assertThat(String.join("\n", s.get("Achats"))).doesNotContain("F-DRAFT");
        assertThat(line(s, "TVA des achats", "TVA, taux normal")).contains("19.000", "190.000");
        assertThat(line(s, "TVA des achats", "non détaillée")).contains("95.000");
        assertThat(line(s, "Banques", "|F-1|")).contains("1,190.000|498,810.000|");
        assertThat(line(s, "Reste à payer", "F-2")).contains("595.000");
        assertThat(String.join("\n", s.get("Reste à payer"))).doesNotContain("|F-1|");
        assertThat(line(s, "À demander", "Facture sans sa pièce")).contains("F-2");
        assertThat(line(s, "À demander", "pas encore validée")).contains("F-DRAFT");
        assertThat(String.join("\n", s.get("À demander"))).as("the payment of an invoice with its paper asks nothing").doesNotContain("Dépense sans pièce");

        // CP1: the pages say the same.
        String review = ok(get(gerant, "/api/periods/review?month=" + month));
        List<Object> closing = JsonPath.read(review, "$.pots[?(@.name == 'BQ-1')].closing");
        assertThat(new BigDecimal(closing.getFirst().toString())).isEqualByComparingTo("498810");
        assertThat(line(s, "Banques", "Solde à la fin")).contains("498,810.000");
        BigDecimal left = jdbc.queryForObject("select sum(left_to_pay) from payable where org_id = ?", BigDecimal.class, org);
        assertThat(left).isEqualByComparingTo("595");
        assertThat(line(s, "Reste à payer", "Total")).contains("595.000");
        assertThat(new String(zip.get("LISEZ-MOI.txt"), StandardCharsets.UTF_8)).contains("PROVISOIRE", "aucun numéro de compte comptable", "1 fichiers").contains("À demander : 2 lignes");
        assertThat(open).isNotNull();
    }

    /** CP5: the accountant already has a file. The next one says what is no longer true in it. */
    @Test
    void theSecondFile_saysWhatChanged() throws Exception {
        assertThat(JsonPath.<Object>read(known(), "$.at")).isNull();
        UUID one = invoice("F-1", 100, null);
        invoice("F-2", 200, null);
        invoice("F-3", 300, null);
        take(gerant);
        assertThat(num(known(), "$.changed")).isZero();

        jdbc.update("update facture set notes = 'rien' where id = ?", one);
        assertThat(num(known(), "$.changed")).as("a note is not a figure").isZero();
        jdbc.update("update facture set status = 'CANCELLED' where id = ?", one);
        invoice("F-4", 400, null);
        assertThat(num(known(), "$.changed")).isEqualByComparingTo("2");
        Map<String, List<String>> s = sheets(take(gerant));
        assertThat(line(s, "Changé depuis", "F-1")).contains("Annulée");
        assertThat(line(s, "Changé depuis", "F-4")).contains("Ajoutée");
        assertThat(String.join("\n", s.get("Changé depuis"))).doesNotContain("F-2", "F-3");
        assertThat(num(known(), "$.changed")).as("asked again: nothing new").isZero();
        assertThat(jdbc.queryForObject("select count(*) from accountant_pack where org_id = ?", Integer.class, org)).isEqualTo(2);
    }

    @Test
    void whoMayTakeIt() throws Exception {
        invoice("SECRET-1", 100, paper("a.pdf"));
        assertThat(get(member("CHEF_CHANTIER", site), "/api/periods/accountant/file?month=" + month).statusCode()).isEqualTo(403);
        assertThat(get(member("CHEF_CHANTIER", site), "/api/periods/accountant?month=" + month).statusCode()).isEqualTo(403);
        Map<String, byte[]> other = take(stranger());
        assertThat(other.keySet()).noneMatch(n -> n.startsWith("pieces/"));
        assertThat(sheets(other).values().toString()).doesNotContain("SECRET-1", "498", "500,000");
        assertThat(get(gerant, "/api/periods/accountant/file?month=2026-13").statusCode()).isBetween(400, 499);
    }

    /** A paper lost by the storage never stops the file: it is said. */
    @Test
    void aLostPaper_isSaid() throws Exception {
        UUID doc = paper("perdue.pdf");
        invoice("F-1", 100, doc);
        storage.delete(jdbc.queryForObject("select storage_key from document_revision where document_id = ?", String.class, doc));
        Map<String, byte[]> zip = take(gerant);
        assertThat(zip.keySet()).noneMatch(n -> n.startsWith("pieces/"));
        assertThat(line(sheets(zip), "À demander", "absente du stockage")).contains("F-1");
    }

    // ── helpers ──

    private String known() { return ok(get(gerant, "/api/periods/accountant?month=" + month)); }

    private Map<String, byte[]> take(String session) throws Exception {
        last = HttpClient.newHttpClient().send(HttpRequest.newBuilder(uri("/api/periods/accountant/file?month=" + month)).header("Cookie", session).GET().build(), HttpResponse.BodyHandlers.ofByteArray());
        assertThat(last.statusCode()).as(new String(last.body(), 0, Math.min(300, last.body().length))).isEqualTo(200);
        Map<String, byte[]> all = new LinkedHashMap<>();
        try (ZipInputStream in = new ZipInputStream(new ByteArrayInputStream(last.body()), StandardCharsets.UTF_8)) {
            for (ZipEntry e = in.getNextEntry(); e != null; e = in.getNextEntry()) all.put(e.getName(), in.readAllBytes());
        }
        return all;
    }

    private static Map<String, List<String>> sheets(Map<String, byte[]> zip) throws Exception {
        Map<String, List<String>> all = new LinkedHashMap<>();
        DataFormatter shown = new DataFormatter(java.util.Locale.US);
        byte[] excel = zip.entrySet().stream().filter(e -> e.getKey().endsWith(".xlsx")).findFirst().orElseThrow().getValue();
        try (XSSFWorkbook book = new XSSFWorkbook(new ByteArrayInputStream(excel))) {
            for (Sheet s : book) {
                List<String> lines = new ArrayList<>();
                for (Row row : s) {
                    StringBuilder line = new StringBuilder("|");
                    row.forEach(c -> line.append(shown.formatCellValue(c)).append('|'));
                    lines.add(line.toString());
                }
                all.put(s.getSheetName(), lines);
            }
        }
        return all;
    }

    private static String line(Map<String, List<String>> sheets, String sheet, String has) { return sheets.get(sheet).stream().filter(l -> l.contains(has)).findFirst().orElse("no line with " + has + " in " + sheets.get(sheet)); }

    private UUID paper(String name) {
        UUID folder = id("insert into doc_folder (project_id, name) values (?, ?) returning id", site, "D " + UUID.randomUUID());
        UUID doc = id("insert into document (org_id, folder_id, title, doc_type, status, created_by) values (?, ?, 'Pièce', 'FACTURE', 'APPROVED', ?) returning id", org, folder, gerantId);
        String key = org + "/" + UUID.randomUUID();
        storage.save(key, PHOTO, "application/pdf");
        jdbc.update("insert into document_revision (document_id, rev_label, file_name, storage_key, mime_type, size_bytes, created_by) values (?, 'A', ?, ?, 'application/pdf', ?, ?)", doc, name, key, PHOTO.length, gerantId);
        return doc;
    }

    private UUID invoice(String number, int ttc, UUID document) { return invoice(number, ttc, document, "VALIDATED"); }

    private UUID invoice(String number, int ttc, UUID document, String status) {
        BigDecimal ht = BigDecimal.valueOf(ttc).multiply(new BigDecimal(100)).divide(new BigDecimal(119), 3, java.math.RoundingMode.HALF_UP);
        UUID f = id("insert into facture (org_id, project_id, supplier_party_id, reference, invoice_date, status, amount_ht, amount_tva, amount_ttc, document_id, created_by) values (?, ?, ?, ?, ?, 'DRAFT', ?, ?, ?, ?, ?) returning id",
                org, site, supplier, number, today, ht, BigDecimal.valueOf(ttc).subtract(ht), ttc, document, gerantId);
        if (!status.equals("DRAFT")) jdbc.update("update facture set status = ? where id = ?", status, f);
        return f;
    }

    private void pay(UUID invoice, int amount) {
        UUID m = id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, party_id, project_id, payment_mode, label, status, created_by, posted_at) values (?, 'OUT', ?, 'TND', ?, ?, ?, ?, 'VIREMENT', 'Paiement', 'POSTED', ?, now()) returning id",
                org, amount, today, bank, supplier, site, gerantId);
        jdbc.update("insert into payment_allocation (org_id, movement_id, facture_id, amount, created_by) values (?, ?, ?, ?, ?)", org, m, invoice, amount, gerantId);
    }
}
