package tn.hydra.config.demo;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.answer.Refusal;
import tn.hydra.cash.PartyService;
import tn.hydra.cash.ledger.BankPotService;
import tn.hydra.cash.operation.OperationService;
import tn.hydra.config.demo.DemoScenario.DemoContext;
import tn.hydra.field.SiteDayService;
import tn.hydra.field.SiteEntryFiles;
import tn.hydra.field.SiteEntryIntake;
import tn.hydra.field.SiteEntryService;
import tn.hydra.field.SiteTeams;
import tn.hydra.mobile.SubAnswers;
import tn.hydra.modules.HydraModule;
import tn.hydra.modules.Modules;
import tn.hydra.place.LineWork;
import tn.hydra.place.PhoneWork;
import tn.hydra.place.SiteMap;
import tn.hydra.place.StretchChecks;
import tn.hydra.place.StretchDecision;
import tn.hydra.place.StretchMath;
import tn.hydra.process.ProcessService;
import tn.hydra.project.BordereauService;
import tn.hydra.stock.StockCatalog;
import tn.hydra.stock.StockService;
import tn.hydra.subaccess.SubAccounts;
import tn.hydra.subcontract.AttachmentService;
import tn.hydra.subcontract.ContractService;
import tn.hydra.subcontract.SubcontractAccess;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static tn.hydra.config.demo.DemoActs.as;
import static tn.hydra.config.demo.DemoActs.n;

/**
 * T417: what the company of the test holds on the first morning, so that each of the fifteen tasks of docs/product/TEST-THREE-PEOPLE.md can be done alone, in any order.
 * Through the real services, each act by the person of that role. If a task changes, this changes with it.
 */
@Component
@Profile("demo")
class DemoTestData {

    static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    /** What a small company with one chantier uses. All the rest is put aside, and can come back with one press. */
    static final Set<HydraModule> KEPT = EnumSet.of(HydraModule.SITE, HydraModule.TICKET, HydraModule.SUBCONTRACT, HydraModule.CASH);
    static final String FIRM = "Terrassement Essai", HIS_CHIEF = "Chef de pose Essai", CONTRACT = "ST-ESSAI-01";

    private static final String BOSS = DemoTestCompany.BOSS, OFFICE = DemoTestCompany.OFFICE, CHIEF = DemoTestCompany.CHIEF;
    /** An invented alignment near no real work: a point every 60 m, going north-east. */
    private static final double LAT = 35.6000, LNG = 10.0000, NORTH = 0.00036, EAST = 0.00051;

    private final JdbcTemplate jdbc;
    private final SubcontractAccess people;
    private final BordereauService bordereaux;
    private final PartyService parties;
    private final ContractService contracts;
    private final AttachmentService attachments;
    private final SiteMap map;
    private final LineWork lines;
    private final PhoneWork phone;
    private final SiteEntryFiles files;
    private final SiteEntryService entries;
    private final StretchDecision decisions;
    private final SiteTeams teams;
    private final SiteDayService days;
    private final StockCatalog stock;
    private final BankPotService banks;
    private final OperationService operations;
    private final ProcessService processes;
    private final SubAccounts accounts;
    private final SubAnswers answers;
    private final Modules modules;

    DemoTestData(JdbcTemplate jdbc, SubcontractAccess people, BordereauService bordereaux, PartyService parties, ContractService contracts, AttachmentService attachments, SiteMap map, LineWork lines, PhoneWork phone,
                 SiteEntryFiles files, SiteEntryService entries, StretchDecision decisions, SiteTeams teams, SiteDayService days, StockCatalog stock, BankPotService banks, OperationService operations,
                 ProcessService processes, SubAccounts accounts, SubAnswers answers, Modules modules) {
        this.jdbc = jdbc;
        this.people = people;
        this.bordereaux = bordereaux;
        this.parties = parties;
        this.contracts = contracts;
        this.attachments = attachments;
        this.map = map;
        this.lines = lines;
        this.phone = phone;
        this.files = files;
        this.entries = entries;
        this.decisions = decisions;
        this.teams = teams;
        this.days = days;
        this.stock = stock;
        this.banks = banks;
        this.operations = operations;
        this.processes = processes;
        this.accounts = accounts;
        this.answers = answers;
        this.modules = modules;
    }

    void fill(DemoContext ctx) {
        List<UUID> articles = bordereau(ctx);
        UUID line = line(ctx), firm = as(ctx, BOSS, a -> parties.create(a, new PartyService.CreatePartyRequest(FIRM, "SUB", null, null, null)).id());
        UUID contract = contract(ctx, firm, articles);

        // The trench of last week is counted and paid in part; the one of the day before yesterday waits for the second attachement.
        accept(ctx, said(ctx, line, "Tranchée", 0, 180, 6, 9, true, null), contract, articles.get(0), StretchMath.Measure.TRENCH);
        attachement(ctx, contract);
        pay(ctx, firm);
        accept(ctx, said(ctx, line, "Tranchée", 180, 240, 2, 16, true, null), contract, articles.get(0), StretchMath.Measure.TRENCH);

        // What the three people find: one to accept, one whose photo shows nothing, one that came back to the chef.
        said(ctx, line, "Tranchée", 240, 300, 1, 11, true, null);
        said(ctx, line, "Pose", 0, 60, 1, 15, false, null);
        UUID wrong = said(ctx, line, "Pose", 60, 120, 1, 16, true, null);
        as(ctx, OFFICE, a -> entries.refuse(a, wrong, new Refusal("QUANTITY", "La pose s'arrête à 30 m après P2, pas au point P3", null)));

        yesterday(ctx);
        as(ctx, BOSS, a -> List.of(stock.createItem(a, new StockService.CreateItemRequest("CIM50", "Ciment sac 50 kg", "U")), stock.createItem(a, new StockService.CreateItemRequest("SABLE", "Sable", "M3")),
                stock.createItem(a, new StockService.CreateItemRequest("TPE160", "Tube PEHD DN 160", "ML")), stock.createItem(a, new StockService.CreateItemRequest("GRILLAGE", "Grillage avertisseur", "ML"))));
        hisAccount(ctx, firm, contract);
        as(ctx, BOSS, a -> {
            for (HydraModule m : HydraModule.values()) if (!KEPT.contains(m)) modules.turn(ctx.orgId(), ctx.userId(BOSS), m.name(), false);
            return null;
        });
    }

    private List<UUID> bordereau(DemoContext ctx) {
        String[][] articles = {{"1.1", "Fouille en tranchée", "M3", "1000", "30"}, {"1.2", "Pose de conduite DN 160", "ML", "900", "45"}, {"1.3", "Remblai et compactage", "M3", "900", "14"}};
        return as(ctx, BOSS, a -> {
            UUID version = bordereaux.createVersion(a, ctx.projectId(), new BordereauService.CreateVersionRequest("Initial", null, null)).id();
            for (int i = 0; i < articles.length; i++) {
                String[] x = articles[i];
                jdbc.update("insert into bordereau_line (org_id, version_id, section_path, article_no, sort_order, designation, unit_raw, unit, quantity, unit_price) values (?, ?, array['Lot 1 Conduite'], ?, ?, ?, ?, ?, ?, ?)",
                        ctx.orgId(), version, x[0], i + 1, x[1], x[2], x[2], n(x[3]), n(x[4]));
            }
            bordereaux.activateVersion(a, ctx.projectId(), version);
            return jdbc.queryForList("select article_key from bordereau_article where org_id = ? and project_id = ? order by sort_order", String.class, ctx.orgId(), ctx.projectId()).stream().map(UUID::fromString).toList();
        });
    }

    private UUID line(DemoContext ctx) {
        UUID line = UUID.randomUUID();
        StringBuilder points = new StringBuilder("Point;PK;Latitude;Longitude;Profondeur;Diamètre\n");
        for (int i = 0; i <= 15; i++) points.append("P%d;%d;%s;%s;1,40;160\n".formatted(i + 1, i * 60, at(LAT, i * NORTH), at(LNG, i * EAST)));
        return as(ctx, BOSS, a -> {
            map.place(people.me(a), ctx.projectId(), new SiteMap.Position(at(LAT, 0), at(LNG, 0)));
            lines.save(people.me(a), new LineWork.Write(line, ctx.projectId(), "Conduite principale", points.toString(), null));
            return line;
        });
    }

    private UUID contract(DemoContext ctx, UUID firm, List<UUID> articles) {
        return as(ctx, OFFICE, a -> contracts.create(people.me(a), new ContractService.ContractRequest(CONTRACT, "Terrassement et pose", ctx.projectId(), firm, ctx.today().minusDays(25), "HT", n("19"), n("10"), null, "ASK", null,
                List.of(new ContractService.LineRequest(null, "T1", "Fouille en tranchée", "M3", n("1000"), n("20.000"), articles.get(0)), new ContractService.LineRequest(null, "T2", "Pose de conduite DN 160", "ML", n("900"), n("12.000"), articles.get(1)),
                        new ContractService.LineRequest(null, "T3", "Remblai et compactage", "M3", n("900"), n("8.000"), articles.get(2))), null)));
    }

    /** As the phone of the chef says it: a photo, a stretch of the line, at that hour. */
    private UUID said(DemoContext ctx, UUID line, String step, int from, int to, int daysAgo, int hour, boolean clear, UUID corrects) {
        UUID id = UUID.randomUUID();
        Instant when = when(ctx, daysAgo, hour);
        return as(ctx, CHIEF, a -> {
            phone.say(a, new SiteEntryService.NewEntry(id, ctx.projectId(), "WORK", when, null, null, null, null, null, null, null, corrects, null),
                    new SiteEntryIntake.FromPhone(null, 0, at(LAT, to / 60d * NORTH), at(LNG, to / 60d * EAST), n("6"), when, false, 1, null),
                    new PhoneWork.Place(line, null, step, n("" + from), n("" + to), true, null, null, null, null, null, null, null));
            files.receive(a, id, UUID.randomUUID(), false, clear ? DemoPlaces.photo(step + " " + from + " - " + to + " m") : DemoPlaces.darkPhoto());
            return id;
        });
    }

    private void accept(DemoContext ctx, UUID entry, UUID contract, UUID article, StretchMath.Measure measure) {
        as(ctx, OFFICE, a -> decisions.accept(people.me(a), a, entry, new StretchChecks.Ask(null, null, contract.toString(), List.of(new StretchChecks.Line(article, measure, null)), null)));
    }

    /** The first one: what was accepted of the trench, made by the office, validated by the gérant. */
    private void attachement(DemoContext ctx, UUID contract) {
        BigDecimal dug = jdbc.queryForObject("select sum(done_quantity) from site_entry where org_id = ? and project_id = ? and status = 'ACCEPTED'", BigDecimal.class, ctx.orgId(), ctx.projectId());
        UUID line = jdbc.queryForObject("select id from sub_contract_line where contract_id = ? order by position limit 1", UUID.class, contract);
        UUID id = as(ctx, OFFICE, a -> attachments.open(people.me(a), contract, new AttachmentService.AttachmentRequest(ctx.today().minusDays(5), null, List.of(new AttachmentService.Qty(line, dug)), null)));
        as(ctx, BOSS, a -> attachments.validate(people.me(a), id, 0, null));
    }

    private void pay(DemoContext ctx, UUID firm) {
        UUID bank = as(ctx, BOSS, a -> banks.create(a, new BankPotService.CreateBankPotRequest("Banque Essai", "Compte courant", null)).id());
        as(ctx, BOSS, a -> operations.save(a, new OperationService.Request(UUID.randomUUID(), "IN", true, null, n("60000.000"), ctx.today().minusDays(20), null, bank, ctx.projectId(), null, null, null,
                "Avance du client", null, null, null, null, null, null, null, null, "VIREMENT", null, null)).id());
        UUID paid = as(ctx, OFFICE, a -> operations.save(a, new OperationService.Request(UUID.randomUUID(), "OUT", true, null, n("2000.000"), ctx.today().minusDays(4), bank, null, ctx.projectId(), firm, null, null,
                "Premier versement au sous-traitant", null, null, null, "Situation", "SOUS_TRAITANCE", null, null, null, "VIREMENT", null, null)).id());
        UUID visas = jdbc.queryForObject("select process_instance_id from cash_movement where id = ?", UUID.class, paid);
        for (UUID step = pending(visas); step != null; step = pending(visas)) {
            UUID s = step;
            as(ctx, BOSS, a -> processes.completeStep(a, visas, s, new ProcessService.CompleteStepRequest("Bon pour paiement", null)));
        }
    }

    private UUID pending(UUID instance) { return jdbc.queryForList("select id from process_step_instance where instance_id = ? and status = 'PENDING' order by step_order limit 1", UUID.class, instance).stream().findFirst().orElse(null); }

    private void yesterday(DemoContext ctx) {
        UUID team = as(ctx, BOSS, a -> teams.add(people.me(a), ctx.projectId(), new SiteTeams.NewTeam("Équipe de pose", ctx.userId(CHIEF), null, List.of(new SiteTeams.Trade("Poseur", n("2")), new SiteTeams.Trade("Manœuvre", n("4"))), null)));
        as(ctx, CHIEF, a -> days.save(a, new SiteDayService.NewDay(UUID.randomUUID(), ctx.projectId(), ctx.today().minusDays(1), null, null, List.of(
                new SiteDayService.NewLine("PEOPLE", "Poseur", n("2"), n("8"), null, null, null, null, null), new SiteDayService.NewLine("PEOPLE", "Manœuvre", n("4"), n("8"), null, null, null, null, null),
                new SiteDayService.NewLine("MACHINE", "Pelle 1", n("1"), n("8"), null, null, null, null, null)), List.of(), List.of(), team, false, List.of()), List.of()));
    }

    /** The door is open and the person is known. His code lives 15 minutes, so the office shows it on the day of the test: it is one of its five tasks. */
    private void hisAccount(DemoContext ctx, UUID firm, UUID contract) {
        as(ctx, BOSS, a -> { accounts.door(a, true); return accounts.open(a, firm, HIS_CHIEF); });
        UUID person = jdbc.queryForObject("select id from sub_person where org_id = ? and party_id = ?", UUID.class, ctx.orgId(), firm), team = UUID.randomUUID();
        LocalDate day = ctx.today().minusDays(1);
        jdbc.update("insert into sub_proposal (id, org_id, project_id, contract_id, person_id, kind, day, captured_at) values (?, ?, ?, ?, ?, 'TEAM', ?, ?)", team, ctx.orgId(), ctx.projectId(), contract, person, day, Timestamp.from(when(ctx, 1, 17)));
        jdbc.update("insert into sub_proposal_line (org_id, proposal_id, position, kind, name, quantity, hours) values (?, ?, 0, 'PEOPLE', 'Manœuvre', 9, 8)", ctx.orgId(), team);
        as(ctx, CHIEF, a -> answers.answer(a, UUID.randomUUID(), new SubAnswers.Answer(team, false, "COUNT"), new SiteEntryIntake.FromPhone(null, null, null, null, null, null, false, 0, null)));
    }

    private static Instant when(DemoContext ctx, int daysAgo, int hour) { return ctx.today().minusDays(daysAgo).atTime(LocalTime.of(hour, 10)).atZone(TUNIS).toInstant(); }

    private static BigDecimal at(double start, double more) { return BigDecimal.valueOf(Math.round((start + more) * 1e6), 6); }
}
