package tn.hydra.project;

import com.jayway.jsonpath.JsonPath;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import tn.hydra.project.BordereauImportService.AnalysedLine;
import tn.hydra.support.WebCompany;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.http.HttpResponse;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** T323: a price list as the clients write it: titles above the table, an article on two rows. The files are built here, with invented articles. */
class PriceListLayoutTest extends WebCompany {

    private static final Object[] TITLE = {"Appel d'offres N° 00/0000", null, null, null, null, null, null, "Sous détail de prix"};
    private static final Object[] HEADER = {"N°", "Désignation des ouvrages et prix en toutes lettres", "Unité", "Quantité", "Prix unitaire", "Montant"};

    @Test
    void theTitleAboveTheTable_isNotTheHeader() throws IOException {
        List<AnalysedLine> lines = read(TITLE, new Object[0], HEADER,
                row("101", "Tube DN 200", "ML", 120, 35.5), row("102", "Vanne DN 200", "U", 4, 900));
        assertThat(lines).extracting(l -> l.row().articleNo()).containsExactly("101", "102");
        assertThat(lines).extracting(l -> l.row().quantity().intValue()).containsExactly(120, 4);
        assertThat(lines).extracting(AnalysedLine::normalisedUnit).containsExactly("ML", "U");
        assertThat(lines.getFirst().montant()).isEqualByComparingTo("4260");
    }

    @Test
    void anArticleOnTwoRows_isOneArticle_withItsNumber() throws IOException {
        List<AnalysedLine> lines = read(TITLE, HEADER,
                row(null, "I - Canalisations", null, null, null),
                row("101", "Tube DN 200", null, null, null), row(null, "Le mètre linéaire : trente-cinq dinars cinq cents millimes", "ML", 120, 35.5),
                row("102", "Vanne DN 200", null, null, null), row(null, "L'unité : ................", "U", 4, null),
                row(null, "TOTAL", null, null, 5000));
        assertThat(lines).extracting(l -> l.row().articleNo()).containsExactly(null, "101", "102");
        assertThat(lines).extracting(l -> l.row().designation()).containsExactly("I - Canalisations", "Tube DN 200", "Vanne DN 200");
        assertThat(lines.get(1).row().quantity()).isEqualByComparingTo("120");
        assertThat(lines.get(1).row().unitPrice()).isEqualByComparingTo("35.5");
        assertThat(lines.get(2).row().unitPrice()).isNull();
        assertThat(lines.get(2).row().sectionPath()).containsExactly("Lot 1", "I - Canalisations");
    }

    /** The second row can carry the end of the name: nothing is lost. */
    @Test
    void theEndOfTheName_isKept() throws IOException {
        List<AnalysedLine> lines = read(HEADER,
                row("1", "Regard de vanne", null, null, null), row(null, "en béton armé dosé à 350 kg", "U", 3, 700),
                row("2", "Fouille en tranchée", null, null, null), row(null, "en terrain ordinaire", "M3", 90, 12),
                row("3", "Remblai", null, null, null), row(null, "avec sable", "M3", 60, 25));
        assertThat(lines).extracting(l -> l.row().designation())
                .containsExactly("Regard de vanne en béton armé dosé à 350 kg", "Fouille en tranchée en terrain ordinaire", "Remblai avec sable");
    }

    /** A numbered title followed by articles without a number stays a title, as before. */
    @Test
    void aNumberedTitle_staysATitle() throws IOException {
        List<AnalysedLine> lines = read(HEADER,
                row("41", "Fourniture de conduites", null, null, null), row(null, "Tube DN 200", "ML", 10, 5), row(null, "Tube DN 300", "ML", 20, 9),
                row("42", "Pose de conduites", null, null, null), row(null, "Pose DN 200", "ML", 10, 2), row(null, "Pose DN 300", "ML", 20, 3));
        assertThat(lines).extracting(l -> l.row().designation())
                .containsExactly("Fourniture de conduites", "Tube DN 200", "Tube DN 300", "Pose de conduites", "Pose DN 200", "Pose DN 300");
        assertThat(lines).allMatch(l -> l.row().articleNo() == null);
    }

    @Test
    void withoutAnyQuantity_nothingIsImported() throws IOException {
        String path = "/api/projects/" + site + "/bordereau/import";
        HttpResponse<String> no = send(path, file(HEADER, row("101", "Tube DN 200", "ML", null, 35.5), row("102", "Vanne DN 200", "U", 0, 900)));
        refused(no, 409, "NO_QUANTITY_FOUND");
        assertThat(JsonPath.<String>read(no.body(), "$.message")).contains("Désignation", "Unité", "Quantité");
        assertThat(jdbc.queryForObject("select count(*) from bordereau_version where project_id = ?", Integer.class, site)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from document where org_id = ?", Integer.class, org)).isZero();
    }

    private HttpResponse<String> send(String path, byte[] xlsx) { return form(gerant, path, null, null, "file", List.of(new Sent("bordereau.xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", xlsx))); }

    private static List<AnalysedLine> read(Object[]... rows) throws IOException { return BordereauImportService.parseAndAnalyse(file(rows), List.of()); }

    private static Object[] row(String no, String name, String unit, Number quantity, Number price) { return new Object[] {no, name, unit, quantity, price}; }

    private static byte[] file(Object[]... rows) throws IOException {
        try (XSSFWorkbook book = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = book.createSheet("Lot 1");
            for (int r = 0; r < rows.length; r++) {
                Row row = sheet.createRow(r);
                for (int c = 0; c < rows[r].length; c++) {
                    if (rows[r][c] instanceof Number n) row.createCell(c).setCellValue(n.doubleValue());
                    else if (rows[r][c] != null) row.createCell(c).setCellValue(rows[r][c].toString());
                }
            }
            book.write(out);
            return out.toByteArray();
        }
    }
}
