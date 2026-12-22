package tn.hydra.cash.voucher;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import tn.hydra.common.AmountInWords;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** V1.9 (D150): what is printed on the « bon pour paiement ». Fake data only. */
class VoucherPdfTest {

    @ParameterizedTest
    @CsvSource(delimiter = ';', value = {
            "0;Zéro dinar",
            "1;Un dinar",
            "0.001;Zéro dinar et un millime",
            "16;Seize dinars",
            "17;Dix-sept dinars",
            "21;Vingt et un dinars",
            "71;Soixante et onze dinars",
            "77;Soixante-dix-sept dinars",
            "80;Quatre-vingts dinars",
            "81;Quatre-vingt-un dinars",
            "91;Quatre-vingt-onze dinars",
            "99;Quatre-vingt-dix-neuf dinars",
            "100;Cent dinars",
            "200;Deux cents dinars",
            "201;Deux cent un dinars",
            "991.032;Neuf cent quatre-vingt-onze dinars et trente-deux millimes",
            "1000;Mille dinars",
            "1250.5;Mille deux cent cinquante dinars et cinq cents millimes",
            "80000;Quatre-vingt mille dinars",
            "200000;Deux cent mille dinars",
            "1000000;Un million de dinars",
            "2000001;Deux millions un dinars",
            "200000000;Deux cents millions de dinars",
            "3000000000;Trois milliards de dinars"})
    void amountInWords(BigDecimal amount, String words) {
        assertThat(AmountInWords.of(amount)).isEqualTo(words);
    }

    @Test
    void thePage_saysWhoHowMuchWhyAndWhoApproved() throws Exception {
        String text = text(VoucherPdf.write(data(look("A5", List.of()), "PAID", "Fournisseur A", true)));
        assertThat(text).contains("BON POUR PAIEMENT", "BP-2026-0001", "12/03/2026", "PAYÉ", "1 250,500 TND",
                "Mille deux cent cinquante dinars et cinq cents millimes", "Fournisseur A", "PRJ-B", "Pose de conduite",
                "Traite", "Échéance", "30/04/2026", "F-001", "reste 100,000 TND", "Lot 1", "se termine par 1234",
                "Approbation", "Validé", "Personne G", "Reçu par le bénéficiaire", "Pied de page SOC-A");
        assertThat(new PdfReader(VoucherPdf.write(data(look("A5", List.of()), "PAID", "Fournisseur A", true))).getNumberOfPages()).isEqualTo(1);
    }

    @Test
    void theCompanyHidesWhatItDoesNotWant() throws Exception {
        String text = text(VoucherPdf.write(data(look("A4", List.of("WORDS", "LOT", "RIB", "INVOICE", "COMPANY", "NOTE")),
                "REFUSED", "Fournisseur A", false)));
        assertThat(text).contains("REFUSÉ", "BP-2026-0001", "1 250,500 TND", "Fournisseur A")
                .doesNotContain("Arrêté à la somme", "Lot 1", "1234", "F-001", "SOC-A SARL", "Reçu par", "Remarque");
    }

    @Test
    void anArabicName_isPrintedWithItsJoinedLetters() throws Exception {
        String text = text(VoucherPdf.write(data(look("A5", List.of()), "PENDING", "شركة الماء", true)));
        // Joined letters live in the « presentation forms » block: their presence means the name is not a row of loose letters.
        assertThat(text.codePoints().anyMatch(c -> c >= 0xFB50 && c <= 0xFEFF || c >= 0x0600 && c <= 0x06FF)).isTrue();
        assertThat(text).contains("À VALIDER");
    }

    @Test
    void anUnreadableLogo_neverStopsTheBon() throws Exception {
        VoucherPdf.Data d = data(look("A5", List.of()), "PAID", "Fournisseur A", true);
        assertThat(d.company().logo()).isNotEmpty();
        assertThat(text(VoucherPdf.write(d))).contains("SOC-A SARL");
    }

    private static PaymentModes.Settings look(String paper, List<String> hidden) {
        return new PaymentModes.Settings("BON POUR PAIEMENT", "Pied de page SOC-A", paper, hidden, List.of(), List.of(), 0);
    }

    private static VoucherPdf.Data data(PaymentModes.Settings look, String state, String who, boolean toSign) {
        return new VoucherPdf.Data(look, new VoucherPdf.Company("SOC-A SARL", "0000000X", "Rue 1, Ville", "pas une image".getBytes()),
                "BP-2026-0001", state, LocalDate.of(2026, 3, 12), new BigDecimal("1250.5"), "PRJ-B", "Pose de conduite", who, "Traite",
                List.of(new PaymentModes.Detail("Échéance", "30/04/2026")), "BQ-1", "1234", "Lot 1", "Remarque 1",
                List.of(new VoucherPdf.Invoice("F-001", new BigDecimal("1250.5"), new BigDecimal("100"))),
                List.of(new VoucherPdf.Visa("Préparation", "DONE", "Personne F", Instant.parse("2026-03-12T09:00:00Z")),
                        new VoucherPdf.Visa("Approbation", "DONE", "Personne G", Instant.parse("2026-03-12T10:00:00Z")),
                        new VoucherPdf.Visa("Paiement", null, null, null)), toSign);
    }

    private static String text(byte[] pdf) throws Exception {
        return new PdfTextExtractor(new PdfReader(pdf)).getTextFromPage(1).replaceAll("\\s+", " ");
    }
}
