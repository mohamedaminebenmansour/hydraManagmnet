package tn.hydra.cash.bank;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import tn.hydra.cash.bank.BankFileReader.Line;
import tn.hydra.cash.bank.BankFileReader.Profile;
import tn.hydra.common.BusinessRuleException;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** V1.2 (D140): bank files read without a database. Fake files built here, never a real statement. */
class BankFileReaderTest {

    @Test
    void csvWithFrenchNumbers_debitCredit_andATitleAbove() {
        String csv = """
                Banque A - Relevé de compte BQ-1;;;;
                ;;;;
                Date opération;Date valeur;Libellé;Débit;Crédit;Solde
                03/11/2026;04/11/2026;"VIR RECU CLIENT A";;10 000,000;10 000,000
                05/11/2026;05/11/2026;FRAIS TENUE COMPTE;12,500;;9 987,500
                Total;;;12,500;10 000,000;
                """;
        List<List<String>> rows = BankFileReader.rows(csv.getBytes(StandardCharsets.UTF_8), "releve.csv");
        Profile p = BankFileReader.guess(rows);
        assertThat(p).isNotNull();
        assertThat(p.headerRow()).isEqualTo(2);
        assertThat(p.date()).isEqualTo(0);
        assertThat(p.valueDate()).isEqualTo(1);
        assertThat(p.label()).isEqualTo(2);
        assertThat(p.debit()).isEqualTo(3);
        assertThat(p.credit()).isEqualTo(4);
        assertThat(p.balance()).isEqualTo(5);

        List<Line> lines = BankFileReader.lines(rows, p);
        assertThat(lines).hasSize(2);                                   // title and « Total » skipped
        assertThat(lines.get(0).amount()).isEqualByComparingTo("10000");
        assertThat(lines.get(0).label()).isEqualTo("VIR RECU CLIENT A");
        assertThat(lines.get(1).amount()).isEqualByComparingTo("-12.5");
        assertThat(lines.get(1).balance()).isEqualByComparingTo("9987.5");
        assertThat(lines.get(1).valueDate()).isEqualTo(LocalDate.of(2026, 11, 5));
        BankImportService.checkRunningBalance(lines);                   // consistent: no exception
    }

    @Test
    void excelWithOneSignedAmount_newestFirst_isTurnedAround() throws Exception {
        byte[] xlsx;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet s = wb.createSheet("Relevé");
            Row h = s.createRow(0);
            String[] head = {"Date", "Libellé", "Montant", "Solde"};
            for (int i = 0; i < head.length; i++) h.createCell(i).setCellValue(head[i]);
            Object[][] data = {{"2026-11-10", "CHEQUE 0001", "-250,000", "9 750,000"},
                               {"2026-11-03", "VERSEMENT", "10000", "10000"}};
            for (int r = 0; r < data.length; r++) {
                Row x = s.createRow(r + 1);
                for (int c = 0; c < 4; c++) x.createCell(c).setCellValue((String) data[r][c]);
            }
            wb.write(out);
            xlsx = out.toByteArray();
        }
        List<List<String>> rows = BankFileReader.rows(xlsx, "releve.xlsx");
        Profile p = BankFileReader.guess(rows);
        assertThat(p.amount()).isEqualTo(2);
        assertThat(p.debit()).isNull();
        List<Line> lines = BankFileReader.lines(rows, p);
        assertThat(lines.get(0).opDate()).isEqualTo(LocalDate.of(2026, 11, 3));
        assertThat(lines.get(1).amount()).isEqualByComparingTo("-250");
    }

    @Test
    void numbersAndDatesInTheUsualForms() {
        assertThat(BankFileReader.amount("1 234,567")).isEqualByComparingTo("1234.567");
        assertThat(BankFileReader.amount("1.234,567")).isEqualByComparingTo("1234.567");
        assertThat(BankFileReader.amount("1,234.567")).isEqualByComparingTo("1234.567");
        assertThat(BankFileReader.amount("12,5-")).isEqualByComparingTo("-12.5");
        assertThat(BankFileReader.amount("(40,000)")).isEqualByComparingTo("-40");
        assertThat(BankFileReader.amount("1.234.567")).isEqualByComparingTo("1234567");
        assertThat(BankFileReader.amount("250 TND")).isEqualByComparingTo("250");
        assertThat(BankFileReader.amount("abc")).isNull();
        assertThat(BankFileReader.date("05/11/2026")).isEqualTo(LocalDate.of(2026, 11, 5));
        assertThat(BankFileReader.date("5-11-2026")).isEqualTo(LocalDate.of(2026, 11, 5));
        assertThat(BankFileReader.date("2026-11-05")).isEqualTo(LocalDate.of(2026, 11, 5));
        assertThat(BankFileReader.date("05/11/26")).isEqualTo(LocalDate.of(2026, 11, 5));
        assertThat(BankFileReader.date("Total")).isNull();
    }

    @Test
    void aBrokenRunningBalanceIsRefused() {
        List<Line> lines = List.of(
                new Line(2, LocalDate.of(2026, 11, 3), null, "A", new java.math.BigDecimal("100.000"), new java.math.BigDecimal("100.000")),
                new Line(3, LocalDate.of(2026, 11, 4), null, "B", new java.math.BigDecimal("-10.000"), new java.math.BigDecimal("80.000")));
        assertThatThrownBy(() -> BankImportService.checkRunningBalance(lines))
                .isInstanceOf(BusinessRuleException.class).hasMessageContaining("Ligne 3");
    }
}
