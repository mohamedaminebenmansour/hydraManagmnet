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
import tn.hydra.cash.CashService;
import tn.hydra.cash.PartyService;
import tn.hydra.cash.bank.BankImportService;
import tn.hydra.cash.count.CashCountService;
import tn.hydra.cash.ledger.BankPotService;
import tn.hydra.cash.ledger.TransitService;
import tn.hydra.cash.operation.OperationService;
import tn.hydra.process.ProcessService;
import tn.hydra.purchase.FactureService;
import tn.hydra.tenant.TenantContext;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * DemoArgentScenario (T33) — invented money for the « HYDRA Démo » company, so the money pages are full when people test
 * them and when the screen tests photograph them ({@code docs/core/SCREEN-TESTS.md}).
 *
 * <p>Every name and amount is invented (the repo is public). Every write goes through the real services, as a person of
 * the demo cast would do it: accounts, third parties, receipts, transfers, payment requests and their visas, invoices,
 * one bank statement and one cash count. Idempotent: if the demo company already has a bank account, nothing is done.
 *
 * <p>Off by default ({@code HYDRA_DEMO_MONEY=true} switches it on): what is posted can never be deleted, so a company
 * with money can no longer be removed, and the older demo tests remove theirs after them.
 */
@Component
@Profile("demo")
public class DemoArgentScenario implements DemoScenario {

    private static final Logger log = LoggerFactory.getLogger(DemoArgentScenario.class);
    private static final DateTimeFormatter FR = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    static final String BANK_MAIN = "Compte courant Banque Démo";
    static final String BANK_WORKS = "Compte travaux Banque Exemple";

    private final JdbcTemplate jdbc;
    private final CashService cash;
    private final BankPotService banks;
    private final PartyService parties;
    private final OperationService operations;
    private final ProcessService processes;
    private final TransitService transits;
    private final FactureService invoices;
    private final BankImportService imports;
    private final CashCountService counts;

    public DemoArgentScenario(JdbcTemplate jdbc, CashService cash, BankPotService banks, PartyService parties,
                              OperationService operations, ProcessService processes, TransitService transits,
                              FactureService invoices, BankImportService imports, CashCountService counts) {
        this.jdbc = jdbc;
        this.cash = cash;
        this.banks = banks;
        this.parties = parties;
        this.operations = operations;
        this.processes = processes;
        this.transits = transits;
        this.invoices = invoices;
        this.imports = imports;
        this.counts = counts;
    }

    @Override public String key() { return "argent"; }

    /** Off unless asked: the screen tests and a demo server set it (docs/DEMO.md). */
    @Value("${HYDRA_DEMO_MONEY:false}")
    private boolean enabled;

    /** One transaction: a step that fails leaves no half-seeded money behind. */
    @Override
    @Transactional
    public void apply(DemoContext ctx) {
        if (!enabled) {
            log.info("[DemoArgentScenario] HYDRA_DEMO_MONEY is not true, skipping");
            return;
        }
        seed(ctx);
    }

    /** Seeds once: if the demo company already has a bank account, nothing is done. Call it inside a transaction. */
    void seed(DemoContext ctx) {
        Integer done = jdbc.queryForObject(
                "select count(*) from cash_pot where org_id = ? and type = 'BANK'", Integer.class, ctx.orgId());
        if (done != null && done > 0) {
            log.info("[DemoArgentScenario] the demo company already has a bank account, skipping");
            return;
        }
        new Run(ctx).all();
        log.info("[DemoArgentScenario] done — 2 bank accounts, 2 cash boxes, 5 third parties, receipts, payments, invoices");
    }

    /** One seeding of the demo company: the people, the accounts and the days are read once. */
    private final class Run {
        private final DemoContext ctx;
        private final LocalDate today;
        private final UUID project;
        private final Person gerant;
        private final Person finance;
        private final Person chef;
        private UUID bank;
        private UUID works;
        private UUID box;

        Run(DemoContext ctx) {
            this.ctx = ctx;
            this.today = ctx.today();
            this.project = ctx.projectId();
            this.gerant = person(DemoScenarioRunner.GERANT_EMAIL);
            this.finance = person(DemoScenarioRunner.FINANCE_EMAIL);
            this.chef = person(DemoScenarioRunner.CHEF_EMAIL);
        }

        void all() {
            accounts();
            UUID client = party("CRDA Démo", "OTHER");
            UUID pipes = party("Tuyaux et Raccords Démo", "SUPPLIER");
            UUID hardware = party("Quincaillerie Exemple", "SUPPLIER");
            UUID fuel = party("Station Carburant Démo", "SUPPLIER");
            UUID digger = party("Terrassement Démo SARL", "SUB");

            // Money in: the client pays the start advance, then the first décompte.
            money("IN", "120000.000", -45, null, bank, client, "Avance de démarrage 10 %", "VIREMENT");
            money("IN", "86450.500", -12, null, bank, client, "Décompte provisoire n°1", "VIREMENT");
            // Between accounts: to the works account, then to the site cash box (its holder confirms).
            money("TRANSFER", "30000.000", -20, bank, works, null, "Alimentation compte travaux", "VIREMENT");
            UUID cashOut = money("TRANSFER", "3000.000", -30, bank, box, null, "Alimentation caisse chantier", "ESPECE");
            as(chef, a -> transits.confirm(a, cashOut, new TransitService.ConfirmRequest(new BigDecimal("3000.000"), "Reçu")));
            money("TRANSFER", "1500.000", -2, bank, box, null, "Alimentation caisse chantier", "ESPECE");   // still on its way

            // Invoices from suppliers: one paid in part, one waiting, one with its payment waiting for a visa.
            UUID fa101 = invoice(pipes, "FA-D-101", -25, "Tuyaux PEHD DN 110", "200", "100.000");
            UUID fa202 = invoice(hardware, "FA-D-202", -9, "Vannes et raccords", "35", "100.000");
            UUID fa103 = invoice(pipes, "FA-D-103", -5, "Coudes PEHD DN 110", "50", "100.000");

            approved(pay(bank, pipes, fa101, "15000.000", -15, "VIREMENT", "MATERIEL", "Facture FA-D-101, versement 1", null));
            approved(pay(box, fuel, null, "450.000", -7, "ESPECE", "CARBURANT", "Gasoil tractopelle", "Ticket de la station"));
            approved(pay(works, digger, null, "18000.000", -10, "CHEQUE", "SOUS_TRAITANCE", "Avance sous-traitant", "Avance"));
            pay(works, digger, null, "9500.000", -1, "CHEQUE", "SOUS_TRAITANCE", "Situation n°1 du sous-traitant", "Situation");
            pay(bank, pipes, fa103, "5950.000", 0, "VIREMENT", "MATERIEL", "Facture FA-D-103", null);
            refused(pay(bank, hardware, null, "2200.000", -3, "CHEQUE", "MATERIEL", "Avance sur vannes", "Avance"),
                    "Le montant ne correspond pas au devis");

            secondSite(digger);
            forecast();
            statement();
            as(chef, a -> counts.count(a, box, new CashCountService.CountRequest(null, new BigDecimal("2530.000"),
                    "Comptage de fin de semaine", null)));
            log.debug("[DemoArgentScenario] FA-D-202 {} left to pay", fa202);
        }

        /**
         * T30: the market of the first chantier (its start advance is 10 %), and a second chantier that pays its subcontractor before
         * its client pays anything, so the dashboards show a chantier living on the company's money (A12, above the 20 000 TND default).
         */
        private void secondSite(UUID sub) {
            jdbc.update("update project set contract_value = 1200000, client_name = coalesce(client_name, 'CRDA Démo') where id = ?", project);
            UUID station = jdbc.queryForObject("""
                    insert into project (org_id, name, kind, status, client_name, contract_value, created_by)
                    values (?, 'Démo — Station de pompage', 'CHANTIER', 'ACTIF', 'Commune Démo', 380000, ?) returning id
                    """, UUID.class, ctx.orgId(), gerant.id());
            jdbc.update("insert into project_member (project_id, user_id, project_role, can_upload, created_by) values (?, ?, 'MANAGER', true, ?) on conflict do nothing",
                    station, finance.id(), gerant.id());
            approved(as(finance, a -> operations.save(a, new OperationService.Request(UUID.randomUUID(), "OUT", true, null,
                    new BigDecimal("26000.000"), today.plusDays(-6), bank, null, station, sub, null, null,
                    "Situation n°1 génie civil de la station", null, null, null, "Situation", "SOUS_TRAITANCE", null, null, null, "VIREMENT", null, null)).id()));
        }

        /** T31: what a person types in « Prévision »: the next client décompte at the expected date, the salaries, a leasing, a guarantee. */
        private void forecast() {
            LocalDate salaries = today.getDayOfMonth() <= 28 ? today.withDayOfMonth(28) : today.plusMonths(1).withDayOfMonth(28);
            LocalDate leasing = today.getDayOfMonth() < 5 ? today.withDayOfMonth(5) : today.plusMonths(1).withDayOfMonth(5);
            item("IN", "Décompte provisoire n°2 (date estimée)", "95000.000", today.plusDays(24), null, project, "Le client paie en 40 jours en moyenne");
            item("OUT", "Salaires du personnel", "22000.000", salaries, salaries.plusYears(1), null, null);
            item("OUT", "Leasing tractopelle", "3800.000", leasing, leasing.plusMonths(23), null, "Contrat de 24 mois");
            item("IN", "Retenue de garantie libérée (ancien chantier)", "40000.000", today.plusDays(60), null, null, null);
        }

        private void item(String direction, String label, String amount, LocalDate due, LocalDate until, UUID site, String note) {
            jdbc.update("""
                    insert into cash_forecast_item (org_id, direction, label, amount, due_date, repeat_until, project_id, note, created_by)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, ctx.orgId(), direction, label, new BigDecimal(amount), Date.valueOf(due), until == null ? null : Date.valueOf(until),
                    site, note, finance.id());
        }

        private void accounts() {
            bank = as(gerant, a -> banks.create(a, new BankPotService.CreateBankPotRequest(
                    "Banque Démo", BANK_MAIN, null)).id());
            works = as(gerant, a -> banks.create(a, new BankPotService.CreateBankPotRequest(
                    "Banque Exemple", BANK_WORKS, null)).id());
            as(gerant, a -> cash.ensureCompanyPot(a));
            box = as(gerant, a -> cash.ensureProjectPot(a, project).id());
            as(gerant, a -> banks.setHolder(a, box, new BankPotService.HolderRequest(chef.id())));
        }

        private UUID party(String name, String type) {
            return as(gerant, a -> parties.create(a, new PartyService.CreatePartyRequest(name, type, null, null, null)).id());
        }

        /** A receipt or a transfer, sent at once by the gérant. */
        private UUID money(String kind, String amount, int day, UUID from, UUID to, UUID party, String label, String mode) {
            return as(gerant, a -> operations.save(a, new OperationService.Request(UUID.randomUUID(), kind, true, null,
                    new BigDecimal(amount), today.plusDays(day), from, to, "IN".equals(kind) ? project : null, party,
                    null, null, label, null, null, null, null, null, null, null, null, mode, null, null)).id());
        }

        /** A payment request by the finance person; it waits for the visas. */
        private UUID pay(UUID from, UUID party, UUID invoice, String amount, int day, String mode, String nature,
                         String label, String noInvoiceReason) {
            return as(finance, a -> operations.save(a, new OperationService.Request(UUID.randomUUID(), "OUT", true, null,
                    new BigDecimal(amount), today.plusDays(day), from, null, project, party, invoice, null,
                    label, null, null, null, noInvoiceReason, nature, null, null, null, mode, null, null)).id());
        }

        /** The gérant gives every visa: the payment is posted. */
        private void approved(UUID movement) {
            UUID instance = instanceOf(movement);
            for (UUID step = pending(instance); step != null; step = pending(instance)) {
                UUID s = step;
                as(gerant, a -> processes.completeStep(a, instance, s, new ProcessService.CompleteStepRequest("Bon pour paiement", null)));
            }
        }

        private void refused(UUID movement, String why) {
            UUID instance = instanceOf(movement);
            as(gerant, a -> processes.rejectStep(a, instance, pending(instance), new ProcessService.RejectStepRequest(why)));
        }

        private UUID invoice(UUID supplier, String ref, int day, String what, String qty, String unitPrice) {
            BigDecimal ht = new BigDecimal(qty).multiply(new BigDecimal(unitPrice));
            BigDecimal tva = ht.multiply(new BigDecimal("0.19")).setScale(3, java.math.RoundingMode.HALF_UP);
            UUID id = as(gerant, a -> invoices.create(a, new FactureService.CreateFactureRequest(project, supplier, null, null,
                    ref, today.plusDays(day), today.plusDays(day + 30), ht, tva, ht.add(tva), null, null,
                    List.of(new FactureService.CreateFactureLineRequest(null, null, null, what, new BigDecimal(qty), "U",
                            new BigDecimal(unitPrice), ht, null)))).id());
            as(gerant, a -> invoices.validate(a, id, "Achat direct sans bon de commande (démo)"));
            return id;
        }

        /** The bank statement of the main account: the sure lines are linked, the bank fees are left to explain. */
        private void statement() {
            String[][] lines = {
                    {d(-45), "VIR RECU CRDA DEMO AVANCE", "", "120 000,000", "120 000,000"},
                    {d(-30), "RETRAIT ESPECES CAISSE CHANTIER", "3 000,000", "", "117 000,000"},
                    {d(-20), "VIR EMIS COMPTE TRAVAUX", "30 000,000", "", "87 000,000"},
                    {d(-15), "VIR TUYAUX ET RACCORDS DEMO", "15 000,000", "", "72 000,000"},
                    {d(-12), "VIR RECU CRDA DEMO DECOMPTE 1", "", "86 450,500", "158 450,500"},
                    {d(-10), "FRAIS TENUE DE COMPTE", "35,400", "", "158 415,100"},
                    {d(-8), "COMMISSION SUR VIREMENT", "12,500", "", "158 402,600"}};
            StringBuilder csv = new StringBuilder("Date;Libellé;Débit;Crédit;Solde\n");
            for (String[] l : lines) csv.append(String.join(";", l)).append('\n');
            byte[] file = csv.toString().getBytes(StandardCharsets.UTF_8);
            as(finance, a -> imports.importFile(a, bank, file, "releve-banque-demo.csv",
                    new BankImportService.ImportRequest(null, BigDecimal.ZERO, null)));
        }

        private String d(int day) { return today.plusDays(day).format(FR); }

        private UUID instanceOf(UUID movement) {
            return jdbc.queryForObject("select process_instance_id from cash_movement where id = ?", UUID.class, movement);
        }

        private UUID pending(UUID instance) {
            return jdbc.queryForList("""
                    select id from process_step_instance where instance_id = ? and status = 'PENDING'
                     order by step_order limit 1
                    """, UUID.class, instance).stream().findFirst().orElse(null);
        }

        private Person person(String email) {
            return new Person(ctx.userId(email), ctx.auth(email));
        }

        private <T> T as(Person p, java.util.function.Function<Authentication, T> call) {
            SecurityContextHolder.getContext().setAuthentication(p.auth());
            try {
                Supplier<T> block = () -> call.apply(p.auth());
                return TenantContext.callAs(ctx.orgId(), p.id(), block);
            } finally {
                SecurityContextHolder.clearContext();
            }
        }
    }

    private record Person(UUID id, Authentication auth) {}
}
