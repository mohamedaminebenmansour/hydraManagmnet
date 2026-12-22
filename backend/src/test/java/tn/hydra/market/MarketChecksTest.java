package tn.hydra.market;

import org.junit.jupiter.api.Test;
import tn.hydra.market.MarketChecks.Check;
import tn.hydra.market.MarketChecks.Cumul;
import tn.hydra.market.MarketChecks.Level;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** T40, rules MK8 and MK9 (docs/modules/market/spec.md §5): the checks alone, without a database. */
class MarketChecksTest {

    @Test
    void theMarketQuantity_100_and_110_percent() {
        assertThat(market("1000")).isEmpty();                                        // exactly the market: nothing to say
        assertThat(market("1000.0001")).extracting(Check::level).containsExactly(Level.TODO);
        assertThat(market("1100")).extracting(Check::level).containsExactly(Level.TODO);      // 110 % is not above 110 %
        assertThat(market("1100.0001")).extracting(Check::level).containsExactly(Level.URGENT);
        assertThat(market("1050").getFirst().text()).isEqualTo("« Pose » dépasse le marché de 50 ML (1 050 sur 1 000) : avenant à prévoir.");
        assertThat(market("0")).isEmpty();
    }

    @Test
    void anArticleWithNoMarketQuantity_isUrgentAtOnce() {
        assertThat(MarketChecks.of(List.of(line("Pose", "0", "5")), Map.of(), bd("100"), bd("50"))).extracting(Check::level).containsExactly(Level.URGENT);
    }

    @Test
    void theTotalOfTheMarket_isItsOwnCheck() {
        List<Check> c = MarketChecks.of(List.of(line("Pose", "1000", "900")), Map.of(), bd("25000"), bd("26500"));
        assertThat(c).extracting(Check::code).containsExactly("MARKET_TOTAL");
        assertThat(c.getFirst().text()).contains("1 500,000 TND HT").contains("avenant");
    }

    @Test
    void theSite_with5PercentOfTolerance() {
        assertThat(site("1050", Map.of("Pose", bd("1000")))).isEmpty();
        List<Check> c = site("1051", Map.of("Pose", bd("1000")));
        assertThat(c).extracting(Check::code).containsExactly("SITE");
        assertThat(c.getFirst().text()).contains("1 051 ML décomptés au client, 1 000 acceptés sur le chantier");
    }

    /** Nothing entered is never « all right »: a chantier without entries is not compared; an article without entries is said, but is not a task. */
    @Test
    void noSiteEntry_isSaid_neverCompared() {
        assertThat(site("1051", Map.of())).isEmpty();
        List<Check> c = site("1051", Map.of("Regard", bd("3")));
        assertThat(c).extracting(Check::code).containsExactly("SITE_NONE");
        assertThat(MarketChecks.toDo(c)).isZero();
    }

    @Test
    void urgentFirst() {
        List<Check> c = MarketChecks.of(List.of(line("Pose", "1000", "1050"), line("Regard", "10", "14")), Map.of(), bd("10"), bd("20"));
        assertThat(c).extracting(Check::level).containsExactly(Level.URGENT, Level.TODO, Level.TODO);
        assertThat(MarketChecks.toDo(c)).isEqualTo(3);
    }

    private static List<Check> market(String client) { return MarketChecks.of(List.of(line("Pose", "1000", client)), Map.of(), bd("9"), bd("1")); }

    private static List<Check> site(String client, Map<String, BigDecimal> laid) {
        return MarketChecks.of(List.of(line("Pose", "5000", client)), laid, bd("9"), bd("1"));
    }

    private static Cumul line(String name, String market, String client) { return new Cumul(name, name, "ML", bd(market), bd(client)); }

    private static BigDecimal bd(String s) { return new BigDecimal(s); }
}
