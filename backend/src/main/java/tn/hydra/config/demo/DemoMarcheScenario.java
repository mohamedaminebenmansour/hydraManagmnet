package tn.hydra.config.demo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.field.SiteEntryService;
import tn.hydra.market.DecompteService;
import tn.hydra.market.MarketAccess;
import tn.hydra.market.MarketDetail;
import tn.hydra.market.MarketService;
import tn.hydra.project.BordereauService;
import tn.hydra.tenant.TenantContext;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * DemoMarcheScenario (T40) — the client market of the first demo chantier: a priced bordereau of 1 200 000 TND HT, two issued décomptes and the
 * quantities accepted on site, so « Marchés clients » and the dashboards are full. Two controls speak on purpose: the manholes are beyond the market
 * (more than 10 %) and more pipe was billed than laid.
 *
 * <p>Runs after « argent » (its client and its money), with the same switch {@code HYDRA_DEMO_MONEY}. Invented figures, written through the real
 * services except the bordereau lines, which people import from Excel. Idempotent: a chantier that has a bordereau or a market is left alone.
 */
@Component
@Profile("demo")
public class DemoMarcheScenario implements DemoScenario {

    private static final Logger log = LoggerFactory.getLogger(DemoMarcheScenario.class);

    static final String REFERENCE = "AO-DEMO-01";

    /** n°, designation, unit, market quantity, price, décompte n°1, décompte n°2, accepted on site ("" = nothing entered). */
    private static final String[][] ARTICLES = {
            {"1", "Installation de chantier", "FORFAIT", "1", "45000", "1", "0", ""},
            {"2", "Tranchée pour conduite", "ML", "6000", "25", "1200", "900", "2150"},
            {"3", "Fourniture et pose conduite PEHD DN110", "ML", "6000", "42", "800", "1100", "1700"},
            {"4", "Regard de visite en béton", "U", "12", "4250", "4", "10", "14"},
            {"5", "Réservoir semi-enterré 500 m³", "U", "1", "702000", "0", "0", ""}};

    private final JdbcTemplate jdbc;
    private final BordereauService bordereaux;
    private final MarketAccess access;
    private final MarketService markets;
    private final MarketDetail detail;
    private final DecompteService decomptes;
    private final SiteEntryService entries;

    public DemoMarcheScenario(JdbcTemplate jdbc, BordereauService bordereaux, MarketAccess access, MarketService markets, MarketDetail detail,
                              DecompteService decomptes, SiteEntryService entries) {
        this.jdbc = jdbc;
        this.bordereaux = bordereaux;
        this.access = access;
        this.markets = markets;
        this.detail = detail;
        this.decomptes = decomptes;
        this.entries = entries;
    }

    @Override public String key() { return "marche"; }

    @Value("${HYDRA_DEMO_MONEY:false}")
    private boolean enabled;

    @Override
    @Transactional
    public void apply(DemoContext ctx) {
        if (!enabled) {
            log.info("[DemoMarcheScenario] HYDRA_DEMO_MONEY is not true, skipping");
            return;
        }
        seed(ctx);
    }

    /** Call it inside a transaction, after the money scenario. */
    void seed(DemoContext ctx) {
        UUID client = jdbc.queryForList("select id from party where org_id = ? and name = 'CRDA Démo'", UUID.class, ctx.orgId()).stream().findFirst().orElse(null);
        Integer there = jdbc.queryForObject("""
                select (select count(*) from bordereau_version where project_id = ?) + (select count(*) from mkt_market where project_id = ?)
                """, Integer.class, ctx.projectId(), ctx.projectId());
        if (client == null || (there != null && there > 0)) {
            log.info("[DemoMarcheScenario] no demo client, or the chantier already has a bordereau: skipping");
            return;
        }
        as(ctx, auth -> {
            bordereau(ctx, auth);
            market(ctx, access.me(auth), client);
            work(ctx, auth);
            return null;
        });
        log.info("[DemoMarcheScenario] done — 1 bordereau, 1 client market, 2 décomptes, 3 site entries");
    }

    private void bordereau(DemoContext ctx, Authentication auth) {
        UUID version = bordereaux.createVersion(auth, ctx.projectId(), new BordereauService.CreateVersionRequest("Initial", null, null)).id();
        for (int i = 0; i < ARTICLES.length; i++) {
            String[] a = ARTICLES[i];
            jdbc.update("""
                    insert into bordereau_line (org_id, version_id, section_path, article_no, sort_order, designation, unit_raw, unit, quantity, unit_price)
                    values (?, ?, array['Lot 1 Réseau et réservoir'], ?, ?, ?, ?, ?, ?, ?)
                    """, ctx.orgId(), version, a[0], i + 1, a[1], a[2], a[2], new BigDecimal(a[3]), new BigDecimal(a[4]));
        }
        bordereaux.activateVersion(auth, ctx.projectId(), version);
    }

    /** The advance is the one received in the money scenario (120 000, repaid 10 % of each décompte). */
    private void market(DemoContext ctx, AppUser me, UUID client) {
        LocalDate today = ctx.today();
        UUID id = markets.create(me, new MarketService.MarketRequest(ctx.projectId(), client, REFERENCE, today.minusDays(60), new BigDecimal("19"),
                new BigDecimal("10"), "TTC", new BigDecimal("1.5"), new BigDecimal("25"), new BigDecimal("120000"), new BigDecimal("10"), null, null));
        List<String> keys = detail.read(me, id).lines().stream().map(l -> l.key()).toList();
        for (int n = 0; n < 2; n++) {
            List<DecompteService.Qty> lines = new ArrayList<>();
            for (int i = 0; i < ARTICLES.length; i++) {
                BigDecimal q = new BigDecimal(ARTICLES[i][5 + n]);
                if (q.signum() != 0) lines.add(new DecompteService.Qty(keys.get(i), q));
            }
            UUID did = decomptes.open(me, id, new DecompteService.DecompteRequest(today.minusDays(n == 0 ? 28 : 3), null, null, lines, null));
            decomptes.issue(me, did, 0, null);
        }
    }

    private void work(DemoContext ctx, Authentication auth) {
        for (int i = 0; i < ARTICLES.length; i++) {
            if (ARTICLES[i][7].isEmpty()) continue;
            String key = jdbc.queryForObject("select article_key from bordereau_article where org_id = ? and project_id = ? and sort_order = ?",
                    String.class, ctx.orgId(), ctx.projectId(), i + 1);
            BigDecimal done = new BigDecimal(ARTICLES[i][7]);
            UUID entry = UUID.randomUUID();
            entries.create(auth, new SiteEntryService.NewEntry(entry, ctx.projectId(), "WORK", Instant.now().minus(4, ChronoUnit.DAYS), "Chef de chantier Démo",
                    "Cumul depuis le début : " + ARTICLES[i][1], null, null, done, ARTICLES[i][2], null, null), List.of());
            entries.accept(auth, entry, new SiteEntryService.Accept(null, null, new SiteEntryService.Work(key, done, ARTICLES[i][2])));
        }
    }

    private static <T> void as(DemoContext ctx, java.util.function.Function<Authentication, T> call) {
        Authentication auth = ctx.auth(DemoScenarioRunner.GERANT_EMAIL);
        SecurityContextHolder.getContext().setAuthentication(auth);
        try {
            Supplier<T> block = () -> call.apply(auth);
            TenantContext.callAs(ctx.orgId(), ctx.userId(DemoScenarioRunner.GERANT_EMAIL), block);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
