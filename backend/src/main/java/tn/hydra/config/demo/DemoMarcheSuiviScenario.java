package tn.hydra.config.demo;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Value;
import tn.hydra.market.MarketAccess;
import tn.hydra.market.delay.DelayQuery;
import tn.hydra.market.delay.DelayService;
import tn.hydra.market.delay.DelaySettings;
import tn.hydra.market.delay.StopService;
import tn.hydra.tenant.TenantContext;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * DemoMarcheSuiviScenario (T94) — the contract card, the orders and the stops of the demo market: 180 days that end in 26 days, one stop accepted, one without an answer, one still open.
 * Runs after « marche » (the beans run in the order of their names), with the same switch {@code HYDRA_DEMO_MONEY}. Invented, written through the real services. Idempotent: a market that has a card is left alone.
 */
@Component
@Profile("demo")
public class DemoMarcheSuiviScenario implements DemoScenario {

    private final JdbcTemplate jdbc;
    private final MarketAccess access;
    private final DelayService delay;
    private final DelaySettings settings;
    private final StopService stops;

    @Value("${HYDRA_DEMO_MONEY:false}")
    private boolean enabled;

    public DemoMarcheSuiviScenario(JdbcTemplate jdbc, MarketAccess access, DelayService delay, DelaySettings settings, StopService stops) {
        this.jdbc = jdbc;
        this.access = access;
        this.delay = delay;
        this.settings = settings;
        this.stops = stops;
    }

    @Override public String key() { return "marche-suivi"; }

    @Override
    @Transactional
    public void apply(DemoContext ctx) {
        if (!enabled) return;
        List<UUID> market = jdbc.queryForList("select id from mkt_market where org_id = ? and reference = ? and id not in (select market_id from mkt_contract_card)", UUID.class,
                ctx.orgId(), DemoMarcheScenario.REFERENCE);
        if (market.isEmpty()) return;
        Authentication auth = ctx.auth(DemoScenarioRunner.GERANT_EMAIL);
        SecurityContextHolder.getContext().setAuthentication(auth);
        try {
            TenantContext.callAs(ctx.orgId(), ctx.userId(DemoScenarioRunner.GERANT_EMAIL), () -> { seed(ctx, auth, market.getFirst()); return null; });
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    private void seed(DemoContext ctx, Authentication auth, UUID market) {
        AppUser me = access.me(auth);
        LocalDate today = ctx.today();
        delay.saveCard(me, market, new DelayQuery.Card(true, 180, "DAY", "DAY_AFTER", BigDecimal.ONE, new BigDecimal("5"), null, 15, 10, 15, new BigDecimal("10"), new BigDecimal("60"), true, true,
                new BigDecimal("3"), 20, today.minusDays(170), null, "Attachement signé, attestation fiscale, attestation CNSS", null, 0, today.minusDays(310), new BigDecimal("10")));
        order(auth, me, market, "START", "01", today.minusDays(160), null, null);
        UUID rain = stop(auth, me, ctx.projectId(), "Pluie", today.minusDays(100), today.minusDays(95), "Tranchée, PK 0+400", new BigDecimal("32"));
        stops.request(auth, me, rain, new StopService.AnswerRequest(today.minusDays(98), "012/2026", 0), null);
        order(auth, me, market, "STOP", "02", today.minusDays(100), null, rain);
        order(auth, me, market, "RESTART", "03", today.minusDays(94), null, null);
        UUID plan = stop(auth, me, ctx.projectId(), "Plan ou décision du client attendu", today.minusDays(24), today.minusDays(17), "Réservoir", null);
        stops.request(auth, me, plan, new StopService.AnswerRequest(today.minusDays(20), "019/2026", 0), null);
        stop(auth, me, ctx.projectId(), "Pluie", today.minusDays(2), null, "Tranchée, PK 2+100", null);
    }

    private void order(Authentication auth, AppUser me, UUID market, String kind, String number, LocalDate day, Integer days, UUID stop) {
        delay.addOrder(auth, me, market, new DelayService.OrderRequest(kind, "OS", number, day, day, day, days, stop, null), null);
    }

    private UUID stop(Authentication auth, AppUser me, UUID project, String cause, LocalDate first, LocalDate last, String place, BigDecimal rain) {
        UUID id = settings.causes(me.getOrgId()).stream().filter(c -> c.label().equals(cause)).findFirst().orElseThrow().id();
        return stops.declare(auth, me, new StopService.StopRequest(UUID.randomUUID(), project, id, first, last, place, null, rain, null, 0), List.of());
    }
}
