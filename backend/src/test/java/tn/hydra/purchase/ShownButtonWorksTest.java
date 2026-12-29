package tn.hydra.purchase;

import com.jayway.jsonpath.JsonPath;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** T362: a button that is shown works, played by role. Finance joins the PDF of an invoice from its page; the office imports the bordereau. Invented data only. */
class ShownButtonWorksTest extends WebCompany {

    private static final Sent PDF = new Sent("facture.pdf", "application/pdf", "%PDF-1.4\n%invented\n".getBytes(StandardCharsets.UTF_8));

    @Test
    void whoWritesTheInvoice_joinsItsPaper_andOpensItAgain() {
        for (String role : List.of("FINANCE", "ACHAT")) {
            String who = member(role, site), id = invoice(who, "F-" + role);
            String document = JsonPath.read(ok(join(who, id, PDF)), "$.documentId");
            assertThat(text(ok(get(who, "/api/factures/" + id)), "$.documentId")).as(role).isEqualTo(document);
            String revision = JsonPath.read(ok(get(who, "/api/documents/" + document + "/revisions")), "$[0].id");
            assertThat(get(who, "/api/documents/" + document + "/revisions/" + revision + "/download").statusCode()).as(role + " opens it").isEqualTo(200);
            refused(join(who, id, PDF), 409, "FACTURE_DOCUMENT_ALREADY_LINKED");
        }
    }

    @Test
    void theWrongPerson_andTheOtherCompany_joinNothing() {
        String id = invoice(gerant, "F-1");
        refused(join(member("CHEF_PROJET", site), id, PDF), 403, "FORBIDDEN");
        refused(join(member("CONDUCTEUR", site), id, PDF), 403, "FORBIDDEN");
        assertThat(join(stranger(), id, PDF).statusCode()).isEqualTo(404);
        assertThat(join(gerant, id, new Sent("facture.exe", "application/octet-stream", new byte[] {1, 2})).statusCode()).isEqualTo(400);
        assertThat(jdbc.queryForObject("select count(*) from document where org_id = ?", Integer.class, org)).as("nothing is left behind").isZero();
    }

    @Test
    void theOffice_importsTheBordereau_twice_andItsFolderStaysClosed() throws IOException {
        String office = member("BUREAU", site), path = "/api/projects/" + site + "/bordereau";
        String version = JsonPath.read(ok(form(office, path + "/import", null, null, "file", List.of(excel(100)))), "$.versionId");
        ok(form(office, path + "/import", null, null, "file", List.of(excel(120))));
        ok(post(office, path + "/versions/" + version + "/activate", "{}"));
        assertThat(jdbc.queryForObject("select count(*) from document_revision r join document d on d.id = r.document_id where d.org_id = ?", Integer.class, org)).as("one file, two revisions").isEqualTo(2);
        assertThat(JsonPath.<Object>read(ok(get(office, path + "/versions")), "$[0].sourceDocumentId")).as("the folder of the prices follows the choice of the company").isNull();
        for (String role : List.of("CONDUCTEUR", "FINANCE")) refused(form(member(role, site), path + "/import", null, null, "file", List.of(excel(5))), 403, "FORBIDDEN");
        assertThat(form(stranger(), path + "/import", null, null, "file", List.of(excel(5))).statusCode()).isIn(403, 404);
    }

    private String invoice(String who, String reference) {
        return JsonPath.read(ok(post(who, "/api/factures", "{\"projectId\":\"" + site + "\",\"supplierPartyId\":\"" + party("SUPPLIER", "F " + reference) + "\",\"reference\":\"" + reference
                + "\",\"invoiceDate\":\"" + today + "\",\"amountHt\":100,\"amountTva\":19,\"amountTtc\":119}")), "$.id");
    }

    private HttpResponse<String> join(String who, String invoice, Sent file) { return form(who, "/api/factures/" + invoice + "/file", null, null, "file", List.of(file)); }

    private static Sent excel(int quantity) throws IOException {
        Object[][] rows = {{"N°", "Désignation", "Unité", "Quantité", "Prix unitaire"}, {"101", "Tube DN 200", "ML", quantity, 35.5}, {"102", "Vanne DN 200", "U", 4, 900}};
        try (XSSFWorkbook book = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            var sheet = book.createSheet("Lot 1");
            for (int r = 0; r < rows.length; r++) {
                Row row = sheet.createRow(r);
                for (int c = 0; c < rows[r].length; c++) if (rows[r][c] instanceof Number n) row.createCell(c).setCellValue(n.doubleValue()); else row.createCell(c).setCellValue(rows[r][c].toString());
            }
            book.write(out);
            return new Sent("bordereau.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", out.toByteArray());
        }
    }
}
