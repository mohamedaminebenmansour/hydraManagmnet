package tn.hydra.report;

import com.jayway.jsonpath.JsonPath;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import tn.hydra.support.WebCompany;

import java.io.ByteArrayInputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T376 (docs/modules/field/rapport-du-mois.md RM9 to RM13): a day on a page, in a PDF and in an Excel, which say the same. Invented data only. */
class SiteReportTest extends WebCompany {

    private static final LocalDate DAY = LocalDate.of(2026, 3, 10);
    private UUID pipe;

    @BeforeEach
    void bordereau() {
        UUID v = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'Initial', 'ACTIVE') returning id", org, site);
        jdbc.update("insert into bordereau_line (org_id, version_id, article_no, sort_order, designation, unit, quantity, unit_price) values (?, ?, '2.4', 1, 'Pose PEHD DN110', 'ml', 400, 100)", org, v);
        pipe = id("select article_id from bordereau_line where version_id = ?", v);
        jdbc.update("update organization set name = translate(name, '0123456789', 'abcdefghij') where id = ?", org);     // its name is made by chance, and could hold the « 999 » that must not be in the paper
    }

    private String url(String what, UUID project, String period) { return "/api/site-days/report" + what + "?projectId=" + project + "&period=" + period; }

    private UUID work(LocalDate day, String quantity, String status) {
        return id("""
                insert into site_entry (id, org_id, project_id, kind, source, author_id, captured_at, article_key, article_label, asked_article_id, quantity, uom, done_quantity, status, refuse_reason, decided_by, decided_at)
                values (gen_random_uuid(), ?, ?, 'WORK', 'web', ?, ?::date + time '10:00', case when ? = 'ACCEPTED' then ?::text end, case when ? = 'ACCEPTED' then 'Pose PEHD DN110' end, ?, ?, 'ml', case when ? = 'ACCEPTED' then ?::numeric end, ?, case when ? = 'REFUSED' then 'Article inventé' end, case when ? <> 'PENDING' then ?::uuid end, case when ? <> 'PENDING' then now() end) returning id""",
                org, site, gerantId, day, status, pipe.toString(), status, pipe, new BigDecimal(quantity), status, new BigDecimal(quantity), status, status, status, gerantId, status);
    }

    private String pdf(String path) throws Exception {
        PdfReader r = new PdfReader(bytes(gerant, path));
        StringBuilder all = new StringBuilder();
        for (int i = 1; i <= r.getNumberOfPages(); i++) all.append(new PdfTextExtractor(r).getTextFromPage(i)).append(' ');
        return all.toString().replaceAll("\\s+", " ");
    }

    @Test
    void aDay_saysTheSame_onThePage_inThePdf_andInTheExcel() throws Exception {
        work(DAY.minusDays(40), "100", "ACCEPTED");
        UUID placed = work(DAY, "50.5", "ACCEPTED");
        work(DAY, "20", "ACCEPTED");
        work(DAY, "70", "PENDING");
        work(DAY, "999", "REFUSED");
        work(DAY.plusDays(1), "30", "ACCEPTED");
        UUID line = id("insert into lin_line (id, org_id, project_id, name, created_by) values (gen_random_uuid(), ?, ?, 'Conduite A', ?) returning id", org, site, gerantId);
        jdbc.update("insert into lin_measure (entry_id, org_id, line_id, step, from_pk, to_pk) values (?, ?, ?, 'Pose', 0, 50.5)", placed, org, line);
        jdbc.update("insert into site_day_close (id, org_id, project_id, day, closed_by, closed_at) values (gen_random_uuid(), ?, ?, ?, ?, ?::date + time '16:10')", org, site, DAY, gerantId, DAY);

        String p = ok(get(gerant, url("", site, "2026-03-10")));
        assertThat(JsonPath.<String>read(p, "$.kind")).isEqualTo("DAY");
        assertThat(JsonPath.<List<String>>read(p, "$.works[*].number")).containsExactly("2.4");
        assertThat(num(p, "$.works[0].month")).isEqualByComparingTo("70.5");
        assertThat(num(p, "$.works[0].since")).as("the days after are not in the report of this day").isEqualByComparingTo("170.5");
        assertThat(JsonPath.<Integer>read(p, "$.waiting")).isOne();
        assertThat(num(p, "$.waits[0].quantity")).as("said apart").isEqualByComparingTo("70");
        assertThat(JsonPath.<List<String>>read(p, "$.pieces[*].where")).contains("Conduite A : de 0+000 à 0+051");
        assertThat(JsonPath.<List<Object>>read(p, "$.closed")).hasSize(1);
        assertThat(p).doesNotContain(":999", "amount", "price");

        String paper = pdf(url("/pdf", site, "2026-03-10"));
        assertThat(paper).contains("Rapport du mardi 10 mars 2026", "PRJ-A", "Pose PEHD DN110", "70,5", "170,5", "42,6", "pas compté dans ce rapport", "70 ml", "Conduite A", "Journée finie").doesNotContain("999");

        try (XSSFWorkbook book = new XSSFWorkbook(new ByteArrayInputStream(bytes(gerant, url("/excel", site, "2026-03-10"))))) {
            Row row = book.getSheet("Travaux").getRow(1);
            assertThat(row.getCell(0).getStringCellValue()).isEqualTo("2.4");
            assertThat(row.getCell(5).getNumericCellValue()).isEqualTo(70.5);
            assertThat(row.getCell(6).getNumericCellValue()).isEqualTo(170.5);
            double days = 0;
            for (int i = 1; i <= book.getSheet("Jour par jour").getLastRowNum(); i++) days += book.getSheet("Jour par jour").getRow(i).getCell(5).getNumericCellValue();
            assertThat(days).as("the lines make the total").isEqualTo(70.5);
            assertThat(book.getSheet("À vérifier, pas compté").getRow(1).getCell(5).getNumericCellValue()).isEqualTo(70);
        }
    }

    /** The photo taken that day is in the paper; one that waits is not. */
    @Test
    void thePhotos_ofTheDay_areInThePdf() {
        String day = LocalDate.now(java.time.ZoneId.of("Africa/Tunis")).toString(), empty = url("/pdf", site, day);
        int before = bytes(gerant, empty).length;
        UUID entry = UUID.randomUUID();
        ok(form(gerant, "/api/field-entries", "entry", "{\"id\":\"" + entry + "\",\"projectId\":\"" + site + "\",\"kind\":\"WORK\",\"quantity\":12,\"uom\":\"ml\",\"articleId\":\"" + pipe + "\"}", "files", "image/png", 1));
        assertThat(JsonPath.<List<Object>>read(ok(get(gerant, url("", site, day))), "$.photos")).isEmpty();
        jdbc.update("update site_entry set status = 'ACCEPTED', article_key = ?::text, article_label = 'Pose PEHD DN110', done_quantity = 12, decided_by = ?, decided_at = now() where id = ?", pipe.toString(), gerantId, entry);
        assertThat(JsonPath.<List<Object>>read(ok(get(gerant, url("", site, day))), "$.photos")).hasSize(1);
        assertThat(new String(bytes(gerant, empty), java.nio.charset.StandardCharsets.ISO_8859_1)).contains("/Subtype/Image");
        assertThat(bytes(gerant, empty).length).isGreaterThan(before);
    }

    @Test
    void anEmptyDay_isSaidEmpty_andABadPeriod_isRefused() throws Exception {
        assertThat(pdf(url("/pdf", site, "2026-03-10"))).contains("Aucune quantité acceptée", "Pas de fiche ce jour", "Aucun arrêt");
        for (String bad : List.of("hier", "2026-13", "2026-03-32", "")) assertThat(get(gerant, url("", site, bad)).statusCode()).as(bad).isEqualTo(400);
    }

    @Test
    void whoSeesTheChantier_seesItsReport() {
        for (String what : List.of("", "/pdf", "/excel")) {
            assertThat(get(member("CONDUCTEUR", site), url(what, site, "2026-03-10")).statusCode()).isEqualTo(200);
            assertThat(get(member("CONDUCTEUR", otherSite), url(what, site, "2026-03-10")).statusCode()).isEqualTo(404);
            assertThat(get(stranger(), url(what, site, "2026-03-10")).statusCode()).isEqualTo(404);
            assertThat(get(member("MECHANIC", site), url(what, site, "2026-03-10")).statusCode()).isEqualTo(403);
        }
    }
}
