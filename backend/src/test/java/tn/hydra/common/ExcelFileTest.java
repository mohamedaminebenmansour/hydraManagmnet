package tn.hydra.common;

import org.apache.commons.compress.archivers.zip.Zip64Mode;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.junit.jupiter.api.Test;
import tn.hydra.exception.BadRequestException;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** T188 (MP6): a file of some KB that becomes hundreds of MB once opened, and an Excel of 200 000 lines, are refused before they are read: the server stays up. */
class ExcelFileTest {

    @Test
    void aZipThatSwells_isRefused() throws IOException {
        byte[] small = zip("xl/worksheets/sheet1.xml", 300, " ".repeat(1_000_000));
        assertThat(small.length).isLessThan(1_000_000);
        refused(small);
    }

    @Test
    void anExcelOf200000Lines_isRefused() throws IOException {
        StringBuilder rows = new StringBuilder();
        for (int i = 0; i < 1000; i++) rows.append("<row r=\"1\"><c r=\"A1\"><v>12345</v></c><c r=\"B1\"><v>6789</v></c><c r=\"C1\" t=\"inlineStr\"><is><t>Tuyau DN 200 PN 16</t></is></c><c r=\"D1\"><v>12</v></c></row>");
        refused(zip("xl/worksheets/sheet1.xml", 200, rows.toString()));
    }

    @Test
    void manySmallFilesInOne_areRefused() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            for (int i = 0; i < 5000; i++) { z.putNextEntry(new ZipEntry("xl/a" + i + ".xml")); z.closeEntry(); }
        }
        refused(out.toByteArray());
    }

    @Test
    void aTextNamedExcel_saysItCannotBeRead() {
        assertThatThrownBy(() -> ExcelFile.open("bonjour".getBytes(StandardCharsets.UTF_8))).isInstanceOf(BadRequestException.class).hasMessageContaining("ne peut pas être lu");
    }

    /** T211: a bank or an accounting program writes its Excel line by line, and marks it « very large » even with two lines. */
    @Test
    void anExcelWrittenLineByLine_isRead() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (SXSSFWorkbook wb = new SXSSFWorkbook()) {
            wb.setZip64Mode(Zip64Mode.Always);
            wb.createSheet("Relevé").createRow(0).createCell(0).setCellValue("VIREMENT RECU");
            wb.write(out);
        }
        assertThat(SheetRows.read(out.toByteArray(), "releve.xlsx", 500)).isEqualTo(List.of(List.of("VIREMENT RECU")));
    }

    /** What HYDRA writes, any program reads: the simple reader of Java refuses more files than Excel does. */
    @Test
    void anExcelWrittenByHydra_isAnOrdinaryFile() throws IOException {
        byte[] file = ExcelTable.write("Liste", new String[] {"Nom", "Montant"}, List.<Object[]>of(new Object[] {"Alpha", new BigDecimal("12.500")}));
        int parts = 0;
        try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(file))) {
            while (z.getNextEntry() != null) { z.readAllBytes(); parts++; }
        }
        assertThat(parts).isGreaterThan(5);
        assertThat(SheetRows.read(file, "liste.xlsx", 10)).isEqualTo(List.of(List.of("Nom", "Montant"), List.of("Alpha", "12.5")));
    }

    private static void refused(byte[] file) {
        long t = System.nanoTime();
        assertThatThrownBy(() -> ExcelFile.open(file)).isInstanceOfSatisfying(BadRequestException.class, e -> assertThat(e.getCode()).isEqualTo("EXCEL_TOO_BIG")).hasMessageContaining("trop de lignes");
        assertThatThrownBy(() -> SheetRows.read(file, "releve.xlsx", 500)).isInstanceOfSatisfying(BadRequestException.class, e -> assertThat(e.getCode()).isEqualTo("EXCEL_TOO_BIG"));
        assertThat((System.nanoTime() - t) / 1_000_000).as("milliseconds").isLessThan(5000);
    }

    private static byte[] zip(String name, int times, String text) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(out)) {
            z.putNextEntry(new ZipEntry(name));
            byte[] b = text.getBytes(StandardCharsets.UTF_8);
            for (int i = 0; i < times; i++) z.write(b);
            z.closeEntry();
        }
        return out.toByteArray();
    }
}
