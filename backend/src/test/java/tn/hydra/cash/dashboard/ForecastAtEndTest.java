package tn.hydra.cash.dashboard;

import org.junit.jupiter.api.Test;
import tn.hydra.market.MarketPosition.Position;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** T244 (TB13): the forecast is a rule of three on the days of the margin, and stays silent when it would say nothing true. */
class ForecastAtEndTest {

    private static Position market(String market, String works, String opened) {
        return new Position(UUID.randomUUID(), UUID.randomUUID(), market == null ? null : new BigDecimal(market), new BigDecimal(works), BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO,
                LocalDate.of(2026, 12, 10), 1, opened == null ? null : LocalDate.of(2026, 1, 1), opened == null ? null : new BigDecimal(opened));
    }

    private static ClientMargin.Forecast end(Position p, String cost) { return ClientMargin.atEnd(p, new BigDecimal(cost)); }

    @Test
    void theRestCostsLikeTheBeginning() {
        ClientMargin.Forecast f = end(market("100000", "25000", null), "27500");
        assertThat(f.cost()).isEqualByComparingTo("110000");
        assertThat(f.amount()).isEqualByComparingTo("-10000");
        assertThat(f.percent()).isEqualTo(-10);
        assertThat(f.done()).isEqualTo(25);
    }

    @Test
    void afterAStartingPosition_onlyTheWorksSinceThen() {
        ClientMargin.Forecast f = end(market("100000", "60000", "20000"), "30000");   // 40 000 billed since, of 80 000
        assertThat(f.works()).isEqualByComparingTo("80000");
        assertThat(f.amount()).isEqualByComparingTo("20000");
        assertThat(f.done()).isEqualTo(50);
    }

    @Test
    void tooEarly_finished_orNothingWritten_saysNothing() {
        assertThat(end(market("100000", "9999", null), "5000")).as("under a tenth").isNull();
        assertThat(end(market("100000", "100000", null), "5000")).as("all billed: the margin says it").isNull();
        assertThat(end(market("100000", "50000", null), "0")).as("no cost written: not a margin of 100 %").isNull();
        assertThat(end(market(null, "50000", null), "5000")).isNull();
        assertThat(end(market("100000", "60000", "60000"), "5000")).isNull();
    }

    @Test
    void theWorstChantierIsNamed_theOthersAreCounted() {
        assertThat(DashboardWords.losses(Map.of())).isNull();
        assertThat(DashboardWords.losses(Map.of("PRJ-A", new BigDecimal("-10"), "PRJ-B", new BigDecimal("-2500"))))
                .isEqualTo("À ce rythme, PRJ-B finira en perte : −2\u00a0500,000 TND HT, et 1 autre chantier aussi (prévision).");
    }
}
