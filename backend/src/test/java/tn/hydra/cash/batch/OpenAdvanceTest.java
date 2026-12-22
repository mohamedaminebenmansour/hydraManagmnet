package tn.hydra.cash.batch;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T37 A2 (AP3): what is said, and the amount that stays to pay. No database. */
class OpenAdvanceTest {

    @Test
    void aBiggerPayment_saysWhatStaysToPay() {
        assertThat(OpenAdvance.words(open("300"), new BigDecimal("1000"), false))
                .startsWith("Loueur ST-1 garde une avance ouverte de 300,000 TND depuis le 05/12/2026.").contains("il reste 700,000 TND à payer");
    }

    @Test
    void aPaymentTheAdvanceCovers_saysNotToPay() {
        assertThat(OpenAdvance.words(open("300"), new BigDecimal("300"), false)).contains("elle le couvre déjà").doesNotContain("il reste");
        assertThat(OpenAdvance.words(open("300"), new BigDecimal("120.500"), false)).contains("elle le couvre déjà");
    }

    @Test
    void oneMoreAdvance_saysTheTotal_andAnEmptyAmountIsReadable() {
        assertThat(OpenAdvance.words(open("300"), new BigDecimal("200"), true)).endsWith("Avec celle-ci : 500,000 TND.");
        assertThat(OpenAdvance.words(open("300"), null, true)).endsWith("Une avance de plus s'ajoute.");
        assertThat(OpenAdvance.words(open("300"), null, false)).endsWith("Déduisez-la de ce paiement.");
    }

    private static AdvanceQuery.Person open(String amount) {
        BigDecimal a = new BigDecimal(amount);
        return new AdvanceQuery.Person(UUID.randomUUID(), "Loueur ST-1", a, BigDecimal.ZERO, BigDecimal.ZERO, a, LocalDate.of(2026, 12, 5), 17L, false, null);
    }
}
