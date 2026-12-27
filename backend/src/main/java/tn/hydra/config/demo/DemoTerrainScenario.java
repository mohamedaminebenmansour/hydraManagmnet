package tn.hydra.config.demo;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.field.SiteDayService;
import tn.hydra.field.crew.CrewNames;
import tn.hydra.field.crew.CrewSheet;
import tn.hydra.field.SiteDayService.NewLine;
import tn.hydra.field.SiteTeams;
import tn.hydra.field.meeting.Meetings;
import tn.hydra.letter.dated.DatedPapers;
import tn.hydra.field.plan.WeekTasks;
import tn.hydra.guard.CompanyLists;
import tn.hydra.machine.Breakdowns;
import tn.hydra.market.extra.ExtraService;
import tn.hydra.need.SiteRequestAsk;
import tn.hydra.subcontract.AttachmentService;
import tn.hydra.subcontract.ContractService;
import tn.hydra.subcontract.SubcontractAccess;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static tn.hydra.config.demo.DemoActs.as;
import static tn.hydra.config.demo.DemoActs.n;

/**
 * DemoTerrainScenario (T206): the days of the first demo chantier. The contract of the subcontractor who was already paid, with one attachement
 * validated and one to validate; the team and three sheets of the day; one machine that broke down; two things asked; one work in plus.
 *
 * <p>Runs last (after « roles », « argent », « marche », « stock »), with the same switch {@code HYDRA_DEMO_MONEY}. Through the real services, each act
 * by the person of that role. Idempotent: a demo company that has a contract is left alone.
 */
@Component
@Profile("demo")
public class DemoTerrainScenario implements DemoScenario {

    private static final Logger log = LoggerFactory.getLogger(DemoTerrainScenario.class);
    static final String CHIEF = "chantier.demo@demo.hydra.tn", METREUR = "metreur.demo@demo.hydra.tn";

    private final JdbcTemplate jdbc;
    private final SubcontractAccess people;
    private final ContractService contracts;
    private final AttachmentService attachments;
    private final SiteTeams teams;
    private final SiteDayService days;
    private final Breakdowns breakdowns;
    private final SiteRequestAsk needs;
    private final ExtraService extras;
    private final CompanyLists lists;
    private final CrewNames names;
    private final WeekTasks week;
    private final Meetings meetings;
    private final DatedPapers papers;
    private final DemoPlaces spots;

    @Value("${HYDRA_DEMO_MONEY:false}")
    private boolean enabled;

    public DemoTerrainScenario(JdbcTemplate jdbc, SubcontractAccess people, ContractService contracts, AttachmentService attachments, SiteTeams teams,
                               SiteDayService days, Breakdowns breakdowns, SiteRequestAsk needs, ExtraService extras, CompanyLists lists, CrewNames names, WeekTasks week, Meetings meetings, DatedPapers papers, DemoPlaces spots) {
        this.papers = papers;
        this.spots = spots;
        this.meetings = meetings;
        this.week = week;
        this.names = names;
        this.jdbc = jdbc;
        this.people = people;
        this.contracts = contracts;
        this.attachments = attachments;
        this.teams = teams;
        this.days = days;
        this.breakdowns = breakdowns;
        this.needs = needs;
        this.extras = extras;
        this.lists = lists;
    }

    @Override public String key() { return "terrain"; }

    @Override
    @Transactional
    public void apply(DemoContext ctx) {
        if (enabled) seed(ctx);
        else log.info("[DemoTerrainScenario] HYDRA_DEMO_MONEY is not true, skipping");
    }

    /** Call it inside a transaction. */
    void seed(DemoContext ctx) {
        UUID digger = jdbc.queryForList("select id from party where org_id = ? and name = 'Terrassement Démo SARL'", UUID.class, ctx.orgId()).stream().findFirst().orElse(null);
        Integer there = jdbc.queryForObject("select count(*) from sub_contract where org_id = ?", Integer.class, ctx.orgId());
        if (digger == null || there != null && there > 0) {
            log.info("[DemoTerrainScenario] no demo subcontractor, or a contract already exists: skipping");
            return;
        }
        contract(ctx, digger);
        sheets(ctx);
        asked(ctx, digger);
        week(ctx);
        meeting(ctx);
        spots.seed(ctx, article(ctx, 3));
        log.info("[DemoTerrainScenario] done — 1 contract, 2 attachements, 1 team, 3 sheets, 1 breakdown, 2 needs, 1 extra work");
    }

    /** 3 000 m³ at 22 and 6 000 ml at 6,500: 105 000 HT. The advance of 18 000 paid ten days ago is covered by the first attachement. */
    private void contract(DemoContext ctx, UUID digger) {
        LocalDate today = ctx.today();
        UUID id = as(ctx, METREUR, a -> contracts.create(people.me(a), new ContractService.ContractRequest("ST-DEMO-01", "Terrassement et remblai", ctx.projectId(), digger, today.minusDays(55), "HT",
                n("19"), n("10"), n("20"), "ASK", null, List.of(
                new ContractService.LineRequest(null, "T1", "Fouille en tranchée", "M3", n("3000"), n("22.000"), article(ctx, 2)),
                new ContractService.LineRequest(null, "T2", "Remblai et compactage", "ML", n("6000"), n("6.500"), article(ctx, 2))), null)));
        List<UUID> lines = jdbc.queryForList("select id from sub_contract_line where contract_id = ? order by position", UUID.class, id);
        UUID first = attachment(ctx, id, today.minusDays(12), lines, "900", "1100");
        as(ctx, DemoScenarioRunner.FINANCE_EMAIL, a -> attachments.validate(people.me(a), first, 0, null));   // a « Chef de projet »
        attachment(ctx, id, today.minusDays(1), lines, "420", "600");
    }

    private UUID attachment(DemoContext ctx, UUID contract, LocalDate end, List<UUID> lines, String dug, String filled) {
        return as(ctx, METREUR, a -> attachments.open(people.me(a), contract, new AttachmentService.AttachmentRequest(end, null,
                List.of(new AttachmentService.Qty(lines.get(0), n(dug)), new AttachmentService.Qty(lines.get(1), n(filled))), null)));
    }

    private void sheets(DemoContext ctx) {
        UUID chief = ctx.userId(CHIEF);
        UUID team = as(ctx, DemoScenarioRunner.GERANT_EMAIL, a -> teams.add(people.me(a), ctx.projectId(), new SiteTeams.NewTeam("Équipe de pose", chief, null,
                List.of(new SiteTeams.Trade("Poseur", n("4")), new SiteTeams.Trade("Manœuvre", n("6"))), null)));
        as(ctx, DemoScenarioRunner.GERANT_EMAIL, a -> { names.change(people.me(a), new CrewNames.Switch(true, true)); return null; });
        String[][] done = {{"3", "8", "", "120", "85"}, {"2", "8", "", "135", "90"}, {"1", "3", "BREAKDOWN", "40", "30"}};   // day before, hours of the digger, why less, metres laid, litres
        for (String[] d : done) {
            BigDecimal hours = n(d[1]);
            as(ctx, CHIEF, a -> days.save(a, new SiteDayService.NewDay(UUID.randomUUID(), ctx.projectId(), ctx.today().minusDays(Long.parseLong(d[0])), null, null, List.of(
                    new NewLine("PEOPLE", "Manœuvre", n("6"), n("8"), null, null, null, null, null),
                    new NewLine("MACHINE", "Tractopelle 1", n("1"), hours, d[2].isEmpty() ? null : d[2], null, n(d[4]), null, null)),
                    List.of(new SiteDayService.NewWork(UUID.randomUUID(), article(ctx, 3), n(d[3]), "ML")), List.of(), team, false,
                    java.util.stream.Stream.of("Ali (démo)", "Karim (démo)", "Nour (démo)", "Sami (démo)", "Walid (démo)")   // T216: four present, one absent
                            .map(who -> new CrewSheet.NewWorker(who, "Poseur", who.startsWith(d[0].equals("2") ? "Karim" : "Walid") ? "ABSENT" : "PRESENT", null, null)).toList()), List.of()));
        }
        UUID digger = jdbc.queryForObject("select id from site_resource where org_id = ? and name = 'Tractopelle 1'", UUID.class, ctx.orgId());
        as(ctx, CHIEF, a -> {
            breakdowns.report(a, people.me(a), new Breakdowns.NewBreakdown(UUID.randomUUID(), digger, ctx.projectId(), ctx.today().minusDays(1), "Fuite au flexible du bras"), null);
            return null;
        });
    }

    /** T228: last week with its answers, and this week with one thing missing. */
    private void week(DemoContext ctx) {
        LocalDate monday = ctx.today().with(java.time.temporal.TemporalAdjusters.previousOrSame(java.time.DayOfWeek.MONDAY));
        UUID team = jdbc.queryForObject("select id from site_team where org_id = ? and project_id = ? limit 1", UUID.class, ctx.orgId(), ctx.projectId());
        UUID contract = jdbc.queryForObject("select id from sub_contract where org_id = ? and project_id = ? limit 1", UUID.class, ctx.orgId(), ctx.projectId());
        promise(ctx, monday.minusWeeks(1), "Pose de conduite, piste nord", article(ctx, 3), team, null, "600", "ML", null, "DONE", null);
        promise(ctx, monday.minusWeeks(1), "Regards R4 à R6", null, team, null, "3", "U", null, "NOT", "Matériel pas livré");
        promise(ctx, monday.minusWeeks(1), "Fouille en tranchée, piste nord", article(ctx, 2), null, contract, "400", "M3", null, "PART", "Engin en panne");
        promise(ctx, monday, "Pose de conduite, piste sud", article(ctx, 3), team, null, "500", "ML", null, null, null);
        promise(ctx, monday, "Regards R4 à R6", null, team, null, "3", "U", "Tampons en fonte", null, null);
        promise(ctx, monday, "Remblai, piste nord", article(ctx, 2), null, contract, null, null, null, null, null);
    }

    /** T229: the meeting of last week: one task for the chef, one thing the client has to do. */
    private void meeting(DemoContext ctx) {
        LocalDate day = ctx.today().minusDays(6);
        as(ctx, DemoScenarioRunner.GERANT_EMAIL, a -> {
            meetings.decide(a, people.me(a), new Meetings.NewDecision(UUID.randomUUID(), ctx.projectId(), day, "Baliser la traversée de piste", ctx.userId(CHIEF), null, ctx.today().plusDays(2)));
            meetings.decide(a, people.me(a), new Meetings.NewDecision(UUID.randomUUID(), ctx.projectId(), day, "Donner le plan du carrefour", null, "Représentant du client Démo", ctx.today().minusDays(2)));
            paper(ctx, a, "INSURANCE", "Entreprise Démo", "RC-DEMO-1", 18, null);
            paper(ctx, a, "TAX", "Entreprise Démo", null, -3, "À demander au bureau de contrôle des impôts");
            paper(ctx, a, "MACHINE", "Pelle Démo", null, 75, "Visite périodique");
            meetings.save(people.me(a), new Meetings.Write(ctx.projectId(), day, "Gérant, chef de chantier, représentant du client", "Accès par la piste nord jusqu'à la fin du mois.", 0));
            return null;
        });
    }

    private void promise(DemoContext ctx, LocalDate week, String what, UUID article, UUID team, UUID contract, String quantity, String uom, String missing, String result, String cause) {
        UUID id = UUID.randomUUID();
        as(ctx, DemoScenarioRunner.GERANT_EMAIL, a -> {
            this.week.save(people.me(a), new WeekTasks.Write(id, ctx.projectId(), week, what, article, team, contract, 63, quantity == null ? null : n(quantity), uom, missing, null, null));
            if (result != null) this.week.answer(people.me(a), id, new WeekTasks.Answer(result, cause, 0));
            return null;
        });
    }

    private void asked(DemoContext ctx, UUID digger) {
        List<UUID> cement = jdbc.queryForList("select id from stock_item where org_id = ? and code = 'CIM50'", UUID.class, ctx.orgId());
        as(ctx, CHIEF, a -> {
            if (!cement.isEmpty()) needs.ask(a, need(ctx, "MATERIAL", null, cement.getFirst(), "30", "U", 3), List.of());
            needs.ask(a, need(ctx, "PEOPLE", "Deux maçons pour les regards", null, "2", "Personne", 5), List.of());
            UUID why = lists.open(ctx.orgId(), CompanyLists.Kind.EXTRA_CAUSE).getFirst().id();
            return extras.create(a, people.me(a), new ExtraService.NewExtra(UUID.randomUUID(), ctx.projectId(), ctx.today().minusDays(2), why, "Traversée de piste en béton", "PK 1+200",
                    null, n("18"), "ML", "Représentant du client Démo", null, digger, null, true, null),
                    List.of(DemoTachesScenario.tinyJpeg("traversee.jpg")));
        });
    }

    private static SiteRequestAsk.NewRequest need(DemoContext ctx, String kind, String what, UUID item, String quantity, String unit, int inDays) {
        return new SiteRequestAsk.NewRequest(UUID.randomUUID(), ctx.projectId(), kind, what, item, null, n(quantity), unit, ctx.today().plusDays(inDays), false, null, null, null, Instant.now(), null, null, null);
    }

    private UUID article(DemoContext ctx, int order) {
        return UUID.fromString(jdbc.queryForObject("select article_key from bordereau_article where org_id = ? and project_id = ? and sort_order = ?", String.class, ctx.orgId(), ctx.projectId(), order));
    }

    private void paper(DemoContext ctx, Authentication a, String kind, String who, String number, int days, String note) {
        papers.add(people.me(a), new DatedPapers.Write(UUID.randomUUID(), null, kind, who, number, ctx.today().plusDays(days), 30, note, 0));
    }
}
