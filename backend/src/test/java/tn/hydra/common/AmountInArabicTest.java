package tn.hydra.common;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/** T179 (CM9): amounts in Arabic words. */
class AmountInArabicTest {

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "0 | صفر دينار",
            "0.001 | مليم واحد",
            "1 | دينار واحد",
            "2.002 | ديناران ومليمان",
            "3 | ثلاثة دنانير",
            "10.010 | عشرة دنانير وعشرة مليمات",
            "11 | أحد عشر دينارا",
            "25.500 | خمسة وعشرون دينارا وخمسمائة مليم",
            "100 | مائة دينار",
            "101 | مائة ودينار واحد",
            "200 | مائتا دينار",
            "1000 | ألف دينار",
            "2000 | ألفا دينار",
            "12713 | اثنا عشر ألفا وسبعمائة وثلاثة عشر دينارا",
            "100000 | مائة ألف دينار",
            "1000000 | مليون دينار",
            "3250000 | ثلاثة ملايين ومائتان وخمسون ألف دينار"})
    void said(String amount, String words) { assertThat(AmountInArabic.of(new BigDecimal(amount))).isEqualTo(words); }
}
