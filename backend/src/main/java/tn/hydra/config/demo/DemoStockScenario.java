package tn.hydra.config.demo;

import jakarta.persistence.EntityManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.process.ProcessService;
import tn.hydra.purchase.BonLivraisonService;
import tn.hydra.purchase.BonLivraisonService.CreateBlLineRequest;
import tn.hydra.purchase.BonLivraisonService.CreateBlRequest;
import tn.hydra.purchase.PurchaseOrderService;
import tn.hydra.purchase.PurchaseOrderService.CreateBcLineRequest;
import tn.hydra.purchase.PurchaseOrderService.CreateBcRequest;
import tn.hydra.purchase.agreement.MaterialApprovals;
import tn.hydra.purchase.quote.PriceRequestService;
import tn.hydra.purchase.quote.QuoteService;
import tn.hydra.stock.SitePlaces;
import tn.hydra.stock.StockExitService;
import tn.hydra.stock.StockCatalog;
import tn.hydra.stock.StockService;
import tn.hydra.subcontract.SubcontractAccess;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static tn.hydra.config.demo.DemoActs.as;
import static tn.hydra.config.demo.DemoActs.n;

/**
 * DemoStockScenario (T206): what the buyer and the storekeeper of the demo do. Three articles, one order received in part, one order still a draft, one
 * quote compared with nothing yet, the store of the chantier and one exit for the work.
 *
 * <p>Runs after « roles » (its people), « argent » (its suppliers) and « marche » (its bordereau), with the same switch {@code HYDRA_DEMO_MONEY}.
 * Through the real services, each act by the person of that role. Idempotent: a demo company that has an order is left alone.
 */
@Component
@Profile("demo")
public class DemoStockScenario implements DemoScenario {

    private static final Logger log = LoggerFactory.getLogger(DemoStockScenario.class);
    static final String BUYER = "achat.demo@demo.hydra.tn", STORE = "magasin.demo@demo.hydra.tn";

    private final JdbcTemplate jdbc;
    private final StockCatalog stock;
    private final PurchaseOrderService orders;
    private final BonLivraisonService deliveries;
    private final SitePlaces places;
    private final StockExitService exits;
    private final PriceRequestService requests;
    private final QuoteService quotes;
    private final SubcontractAccess people;
    private final ProcessService processes;
    private final EntityManager em;
    private final MaterialApprovals approvals;

    @Value("${HYDRA_DEMO_MONEY:false}")
    private boolean enabled;

    public DemoStockScenario(JdbcTemplate jdbc, StockCatalog stock, PurchaseOrderService orders, BonLivraisonService deliveries, SitePlaces places,
                             StockExitService exits, PriceRequestService requests, QuoteService quotes, SubcontractAccess people, ProcessService processes, EntityManager em,
                             MaterialApprovals approvals) {
        this.approvals = approvals;
        this.jdbc = jdbc;
        this.stock = stock;
        this.orders = orders;
        this.deliveries = deliveries;
        this.places = places;
        this.exits = exits;
        this.requests = requests;
        this.quotes = quotes;
        this.people = people;
        this.processes = processes;
        this.em = em;
    }

    @Override public String key() { return "stock"; }

    @Override
    @Transactional
    public void apply(DemoContext ctx) {
        if (enabled) seed(ctx);
        else log.info("[DemoStockScenario] HYDRA_DEMO_MONEY is not true, skipping");
    }

    /** Call it inside a transaction. */
    void seed(DemoContext ctx) {
        Integer there = jdbc.queryForObject("select count(*) from purchase_order where org_id = ?", Integer.class, ctx.orgId());
        UUID pipes = party(ctx, "Tuyaux et Raccords Démo"), hardware = party(ctx, "Quincaillerie Exemple");
        if (pipes == null || hardware == null || there != null && there > 0) {
            log.info("[DemoStockScenario] no demo supplier, or an order already exists: skipping");
            return;
        }
        LocalDate today = ctx.today();
        UUID tube = item(ctx, "TPE110", "Tube PEHD DN 110 PN 16", "ML"), elbow = item(ctx, "CPE110", "Coude PEHD DN 110", "U"), cement = item(ctx, "CIM50", "Ciment sac 50 kg", "U");

        UUID order = as(ctx, BUYER, a -> {
            UUID id = orders.create(a, new CreateBcRequest(ctx.projectId(), pipes, null, today.minusDays(18), today.minusDays(4), null, null, List.of(
                    new CreateBcLineRequest(tube, n("600"), "ML", n("24.500"), null), new CreateBcLineRequest(elbow, n("40"), "U", n("38.000"), null)))).id();
            orders.confirm(a, id);
            orders.create(a, new CreateBcRequest(ctx.projectId(), hardware, null, today, today.plusDays(6), null, null,
                    List.of(new CreateBcLineRequest(cement, n("120"), "U", n("12.800"), null))));
            return id;
        });
        fresh();
        as(ctx, DemoScenarioRunner.GERANT_EMAIL, a -> visas(a, order));
        fresh();

        UUID store = as(ctx, STORE, a -> places.only(people.me(a), ctx.projectId()));
        as(ctx, STORE, a -> {
            List<UUID> lines = jdbc.queryForList("select id from purchase_order_line where purchase_order_id = ? order by qty_ordered desc", UUID.class, order);
            UUID delivery = deliveries.create(a, new CreateBlRequest(ctx.projectId(), order, pipes, "BL-DEMO-41", store, null, "Le reste arrive la semaine prochaine",
                    List.of(new CreateBlLineRequest(lines.get(0), tube, n("400"), "ML", null), new CreateBlLineRequest(lines.get(1), elbow, n("40"), "U", null)))).id();
            deliveries.post(a, delivery);
            exits.post(a, new StockExitService.NewExit(UUID.randomUUID(), "WORK", store, ctx.projectId(), today, List.of(new StockExitService.NewLine(tube, n("120"))),
                    article(ctx, 3), false, null, "Équipe de pose", null, null), List.of());
            return delivery;
        });
        as(ctx, BUYER, a -> {
            var me = people.me(a);
            UUID shown = UUID.randomUUID();
            approvals.add(me, new MaterialApprovals.NewLine(shown, ctx.projectId(), tube, "Tuyaux et Raccords Démo", "AG-01", today.minusDays(30), null));
            approvals.change(me, shown, new MaterialApprovals.Change("Tuyaux et Raccords Démo", "AG-01", today.minusDays(30), "ACCEPTED", today.minusDays(21), null, 0));
            approvals.add(me, new MaterialApprovals.NewLine(UUID.randomUUID(), ctx.projectId(), cement, "Quincaillerie Exemple", "AG-02", today.minusDays(9), null));
            approvals.add(me, new MaterialApprovals.NewLine(UUID.randomUUID(), ctx.projectId(), elbow, null, null, null, "Fiche technique à demander au fournisseur"));
            UUID need = requests.create(me, new PriceRequestService.Need(ctx.projectId(), "Vannes DN 110 pour les regards", today.plusDays(20),
                    List.of(new PriceRequestService.Line(elbow, n("60"))), null));
            return quotes.create(me, new QuoteService.Draft(ctx.projectId(), hardware, need, "DV-DEMO-7", today.minusDays(1), today.plusDays(30), null, "INCLUDED", null, 10, 30, n("2100.000"),
                    null, List.of(new QuoteService.Line(null, "C110", "Coude PEHD 110", elbow, null, n("60"), "U", n("35.000"), null, n("19"), n("2100.000"))), null));
        });
        log.info("[DemoStockScenario] done — 3 articles, 2 orders, 1 delivery, 1 exit, 1 quote");
    }

    /** In life each act is its own request; here they share one transaction, so what was read before is read again. */
    private void fresh() {
        em.flush();
        em.clear();
    }

    /** Above the threshold of the company, an order waits for its visas: the gérant gives them. */
    private Integer visas(Authentication a, UUID order) {
        int given = 0;
        for (List<UUID> next = waiting(order); !next.isEmpty(); next = waiting(order)) {
            UUID step = next.getFirst(), instance = jdbc.queryForObject("select instance_id from process_step_instance where id = ?", UUID.class, step);
            processes.completeStep(a, instance, step, new ProcessService.CompleteStepRequest("Bon pour commande", null));
            given++;
        }
        return given;
    }

    private List<UUID> waiting(UUID order) {
        return jdbc.queryForList("""
                select s.id from process_step_instance s join process_instance i on i.id = s.instance_id
                 where i.subject_id = ? and s.status = 'PENDING' order by s.step_order limit 1
                """, UUID.class, order);
    }

    private UUID item(DemoContext ctx, String code, String name, String unit) {
        return as(ctx, BUYER, a -> stock.createItem(a, new StockService.CreateItemRequest(code, name, unit)).id());
    }

    private UUID party(DemoContext ctx, String name) {
        return jdbc.queryForList("select id from party where org_id = ? and name = ?", UUID.class, ctx.orgId(), name).stream().findFirst().orElse(null);
    }

    private UUID article(DemoContext ctx, int order) {
        return UUID.fromString(jdbc.queryForObject("select article_key from bordereau_article where org_id = ? and project_id = ? and sort_order = ?", String.class, ctx.orgId(), ctx.projectId(), order));
    }
}
