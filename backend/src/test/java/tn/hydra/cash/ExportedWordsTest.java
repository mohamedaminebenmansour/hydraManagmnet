package tn.hydra.cash;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tn.hydra.support.WebCompany;

import static org.assertj.core.api.Assertions.assertThat;

/** T188 (MP7): a label somebody typed is never run as a formula by the Excel of who opens the export. */
class ExportedWordsTest extends WebCompany {

    @ParameterizedTest
    @ValueSource(strings = {"=1+1", "+216 lien", "-2+3", "@SOMME(A1)", "=HYPERLINK(\"http://x.test\";\"ok\")"})
    void aLabelThatLooksLikeAFormula_staysAWord(String label) {
        id("insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, status, label, created_by) values (?, 'OUT', 10, 'TND', current_date, ?, 'DRAFT', ?, ?) returning id", org, bank, label, gerantId);
        String csv = getAs(gerant, "/api/cash/movements/export", "text/csv").body();
        String line = csv.lines().filter(l -> l.contains("OUT")).findFirst().orElseThrow();
        assertThat(line).contains("'" + label.replace("\"", "\"\"")).doesNotContain(";" + label);
    }

    @Test
    void anAmount_staysANumber() {
        assertThat(getAs(gerant, "/api/cash/movements/export", "text/csv").body()).contains(";500000").doesNotContain("'500000");
    }
}
