package tn.hydra.cash.operation;

import org.junit.jupiter.api.Test;
import tn.hydra.subcontract.Account;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** T182: before a subcontractor is paid, the page also says what was given to him and is not on his account yet. */
class SubcontractorDueTest {

    private static Account.Lines account(int handed) {
        BigDecimal hundred = new BigDecimal("100");
        return Account.of(new Account.Terms(false, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, false, BigDecimal.ZERO), List.of(new Account.Work(hundred, BigDecimal.TEN, hundred)), List.of(), BigDecimal.ZERO, BigDecimal.ZERO, handed);
    }

    @Test
    void nothingWaits_theLineOnlyInforms() {
        assertThat(SubcontractorDue.line(account(0), new BigDecimal("400")).level()).isEqualTo("INFO");
    }

    @Test
    void pipesGivenAndNotDecided_areSaidBeforeThePayment() {
        var line = SubcontractorDue.line(account(2), new BigDecimal("400"));
        assertThat(line.level()).isEqualTo("WARN");
        assertThat(line.text()).contains("2 choses données à ce sous-traitant attendent une décision");
        assertThat(SubcontractorDue.line(account(1), new BigDecimal("400")).text()).contains("Une chose donnée à ce sous-traitant attend une décision");
    }
}
