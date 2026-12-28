package tn.hydra.cash;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import tn.hydra.cash.CashService.BalanceResponse;
import tn.hydra.cash.CashService.CreateMovementRequest;
import tn.hydra.cash.bank.BankController;
import tn.hydra.cash.bank.BankImportService;
import tn.hydra.cash.bank.BankLineQuery;
import tn.hydra.cash.bank.BankMatcher;
import tn.hydra.cash.bank.BankReconcileService;
import tn.hydra.cash.bank.BankReconcileService.CreateRequest;
import tn.hydra.cash.bank.BankReconcileService.MatchGroupRequest;
import tn.hydra.cash.bank.BankReconcileService.MatchRequest;
import tn.hydra.cash.bank.BankUnseenQuery;
import tn.hydra.cash.count.CashCountService;
import tn.hydra.cash.count.CashCountService.BoxSettings;
import tn.hydra.cash.count.CashCountService.CountRequest;
import tn.hydra.cash.count.CashCountService.SurpriseRequest;
import tn.hydra.cash.count.CashGapService;
import tn.hydra.cash.ledger.BankPotService;
import tn.hydra.cash.ledger.CashLedgerController;
import tn.hydra.cash.ledger.CorrectionService;
import tn.hydra.cash.ledger.TransitService;
import tn.hydra.cash.operation.OperationService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.period.MonthChecks.Check;
import tn.hydra.period.PeriodCloseService.CloseRequest;
import tn.hydra.period.PeriodController;
import tn.hydra.process.ProcessService;
import tn.hydra.purchase.BonLivraisonService;
import tn.hydra.purchase.FactureQuery;
import tn.hydra.purchase.FactureService;
import tn.hydra.purchase.PurchaseOrderService;
import tn.hydra.security.HydraUserDetailsService;
import tn.hydra.tenant.TenantContext;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * V1.10 (D154, docs/modules/cash/QUI-FAIT-FOI.md §4): the gaps closed before the trial month, and the whole life of one
 * purchase from the order to the closed month. Runs as hydra_app under RLS and the triggers (CI only). Fake data only.
 */
@SpringBootTest(properties = {
        "spring.datasource.username=" + BeforeTrialTest.APP_USER,
        "spring.datasource.password=${HYDRA_APP_TEST_PASSWORD}",
        "spring.flyway.user=${DB_USER}",
        "spring.flyway.password=${DB_PASSWORD}"})
class BeforeTrialTest {

    static final String URL = "jdbc:postgresql://127.0.0.1:5432/hydra_test";
    static final String APP_USER = "hydra_app";
    static final DateTimeFormatter FR = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @Autowired @Qualifier("system") private JdbcTemplate owner;
    @Autowired private JdbcTemplate app;
    @Autowired private HydraUserDetailsService logins;
    @Autowired private CashService cash;
    @Autowired private CashController cashApi;
    @Autowired private CashLedgerController ledger;
    @Autowired private BankPotService pots;
    @Autowired private BankImportService imports;
    @Autowired private BankReconcileService reconcile;
    @Autowired private BankController bankApi;
    @Autowired private CashCountService counts;
    @Autowired private CashGapService gaps;
    @Autowired private OperationService operations;
    @Autowired private ProcessService visas;
    @Autowired private PurchaseOrderService orders;
    @Autowired private BonLivraisonService deliveries;
    @Autowired private FactureService invoices;
    @Autowired private PeriodController periods;

    @BeforeAll
    static void appRoleCanLogIn() {
        String password = System.getenv("HYDRA_APP_TEST_PASSWORD");
        assumeTrue(password != null && !password.isBlank() && System.getenv("DB_PASSWORD") != null,
                "HYDRA_APP_TEST_PASSWORD / DB_PASSWORD not set (CI only): skipped");
        boolean ok;
        try (Connection c = DriverManager.getConnection(URL, APP_USER, password)) {
            ok = c.isValid(2);
        } catch (SQLException e) {
            ok = false;
        }
        assumeTrue(ok, "hydra_app cannot log in on this database (created by CI only): skipped");
    }

    private record Person(UUID id, String email) {}

    private UUID org;
    private UUID project;
    private Person gerant;
    private Person finance1;
    private Person finance2;
    private Person chef;
    private UUID supplier;
    private UUID bank;
    private UUID box;
    private final LocalDate m = YearMonth.now().minusMonths(1).atDay(1);   // last month: finished, so it can close
    private final String lastMonth = YearMonth.from(m).toString();

    @BeforeEach
    void company() {
        org = owner.queryForObject("insert into organization (name) values (?) returning id", UUID.class,
                "V110 SOC-A " + UUID.randomUUID());
        gerant = person("Gérant", true, null);
        project = owner.queryForObject("insert into project (org_id, name, created_by) values (?, ?, ?) returning id",
                UUID.class, org, "PRJ-B " + UUID.randomUUID(), gerant.id());
        finance1 = person("Trésorier 1", false, "FINANCE");
        finance2 = person("Trésorier 2", false, "FINANCE");
        chef = person("Chef ST-1", false, "CHEF_PROJET");
        supplier = owner.queryForObject("insert into party (org_id, name, type) values (?, 'Fournisseur A', 'SUPPLIER') returning id",
                UUID.class, org);
        bank = bankAccount("BQ-1");
        box = as(gerant, auth -> cash.ensureProjectPot(auth, project).id());
        as(gerant, auth -> pots.setHolder(auth, box, new BankPotService.HolderRequest(chef.id())));
    }

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
        TenantContext.clear();
    }

    // ---- the whole life ----

    @Test
    void fromTheOrderToTheClosedMonth_everyTotalIsTrue() {
        direct("IN", "20000", day(2), null, bank);
        // Order, delivery, invoice.
        UUID item = owner.queryForObject("insert into stock_item (org_id, name, uom, created_by) values (?, 'Ciment', 'sac', ?) returning id",
                UUID.class, org, gerant.id());
        UUID place = owner.queryForObject("""
                insert into stock_location (org_id, type, project_id, name, created_by) values (?, 'SITE', ?, 'Dépôt PRJ-B', ?) returning id
                """, UUID.class, org, project, gerant.id());
        UUID bc = as(gerant, auth -> orders.create(auth, new PurchaseOrderService.CreateBcRequest(project, supplier, null, day(3),
                null, null, null, List.of(new PurchaseOrderService.CreateBcLineRequest(item, new BigDecimal("100"), "sac",
                new BigDecimal("12"), null))))).id();
        assertThat(as(gerant, auth -> orders.confirm(auth, bc)).status()).isEqualTo("CONFIRMED");
        UUID bl = as(gerant, auth -> deliveries.create(auth, new BonLivraisonService.CreateBlRequest(project, bc, supplier, "BL-1",
                place, null, null, List.of(new BonLivraisonService.CreateBlLineRequest(null, item, new BigDecimal("100"), "sac", null))))).id();
        as(gerant, auth -> deliveries.post(auth, bl));
        UUID invoice = as(finance1, auth -> invoices.create(auth, new FactureService.CreateFactureRequest(project, supplier, bc, bl,
                "F-001", day(4), null, null, null, new BigDecimal("1200"), null, null,
                List.of(new FactureService.CreateFactureLineRequest(item, null, null, "Ciment", new BigDecimal("100"), "sac", null, null, null)),
                null))).id();
        as(finance1, auth -> invoices.validate(auth, invoice, "Facture de test sans commande"));

        // Two payments.
        UUID first = pay(invoice, "500", day(6));
        UUID second = pay(invoice, "700", day(7));
        FactureQuery.Balance b = as(finance1, auth -> invoices.detail(auth, invoice)).balance();
        assertThat(b.paid()).isEqualByComparingTo("1200");
        assertThat(b.leftToPay()).isEqualByComparingTo("0");
        assertThat(balance(bank)).isEqualByComparingTo("18800");

        // A transfer partly received: 100 missing, the gérant decides.
        UUID transfer = posted("TRANSFER", "1000", day(8), bank, box);
        as(chef, auth -> ledger.confirm(transfer, new TransitService.ConfirmRequest(new BigDecimal("900"), null), auth));
        assertThat(balance(bank)).isEqualByComparingTo("17800");
        assertThat(balance(box)).isEqualByComparingTo("900");
        UUID gap = owner.queryForObject("select id from cash_gap where org_id = ? and status = 'OPEN'", UUID.class, org);
        as(gerant, auth -> gaps.decide(auth, gap, new CashGapService.DecideRequest("COMPANY", null, null)));

        // A mistake corrected by a reversal: the box is as before.
        UUID mistake = posted("OUT", "40", LocalDate.now(), box, null);
        assertThat(balance(box)).isEqualByComparingTo("860");
        as(gerant, auth -> ledger.reverse(mistake, new CorrectionService.ReverseRequest("saisie en double"), auth));
        assertThat(balance(box)).isEqualByComparingTo("900");
        BigDecimal bankInHydra = balance(bank);

        // The bank shows both payments as one line.
        BankImportService.ImportResponse read = statement(bank, new String[][] {
                {fr(2), "VIR RECU CLIENT A", "", "20000,000", "20000,000"},
                {fr(8), "VIREMENT GROUPE", "1200,000", "", "18800,000"},
                {fr(9), "RETRAIT", "1000,000", "", "17800,000"}});
        assertThat(read.matched()).isEqualTo(2);
        assertThat(read.unexplained()).isEqualTo(1);
        UUID line = open().items().get(0).id();
        assertThat(as(finance1, auth -> invoices.detail(auth, invoice)).payments()).hasSize(2).allSatisfy(p -> {
            assertThat(p.byBank()).isTrue();
            assertThat(p.seenOn()).isNull();
        });
        assertThatThrownBy(() -> as(finance1, auth -> reconcile.createMovement(auth, line, null)))
                .isInstanceOfSatisfying(BusinessRuleException.class, e -> assertThat(e.getCode()).isEqualTo("ALREADY_ENTERED"));
        assertThat(entered(line)).containsExactlyInAnyOrder(first, second);
        as(finance1, auth -> bankApi.matchGroup(line, new MatchGroupRequest(List.of(first, second)), auth));
        assertThat(open().total()).isZero();
        assertThat(unseen(finance1).total()).isZero();
        assertThat(balance(bank)).isEqualByComparingTo(bankInHydra);              // linking never moves money
        BankLineQuery.AccountSummary account = as(finance1, auth -> bankApi.accounts(auth)).get(0);
        assertThat(account.gap()).isEqualByComparingTo("0");
        assertThat(as(finance1, auth -> invoices.detail(auth, invoice)).payments())
                .allSatisfy(p -> assertThat(p.seenOn()).isEqualTo(day(8)));

        // Count, then close.
        assertThat(as(chef, auth -> counts.count(auth, box, total("900"))).gap()).isEqualByComparingTo("0");
        assertThat(codes(as(gerant, auth -> periods.review(auth, lastMonth, null)).blocks())).isEmpty();
        assertThat(as(gerant, auth -> periods.close(auth, new CloseRequest(lastMonth, null))).closed()).isTrue();

        // Another company sees nothing of it.
        UUID other = owner.queryForObject("insert into organization (name) values ('V110 SOC-C') returning id", UUID.class);
        Integer seen = TenantContext.callAs(other, null, () -> app.queryForObject(
                "select (select count(*) from bank_line_part) + (select count(*) from bank_seen)", Integer.class));
        assertThat(seen).isZero();
    }

    // ---- one line for several payments ----

    @Test
    void aGroupIsTheExactSum_andACancelledPaymentOpensTheLineAgain() {
        statement(bank, new String[][] {{fr(5), "VIREMENT GROUPE", "500,000", "", "-500,000"}});
        UUID a = direct("OUT", "300", day(4), bank, null);
        UUID b = direct("OUT", "200", day(4), bank, null);
        UUID c = direct("OUT", "90", day(4), bank, null);
        UUID line = open().items().get(0).id();
        assertThat(entered(line)).containsExactlyInAnyOrder(a, b);
        refused("AMOUNT_DIFFERENT", () -> group(line, a, c));
        refused("MOVEMENTS_REQUIRED", () -> group(line, a, a));
        group(line, a, b);
        assertThat(open().total()).isZero();
        BankLineQuery.LinePage all = as(finance1, auth -> bankApi.lines(null, "ALL", null, null, null, null, 0, 50, auth));
        assertThat(all.items()).singleElement().satisfies(l -> {
            assertThat(l.status()).isEqualTo("MATCHED");
            assertThat(l.parts()).isEqualTo(2);
        });
        refused("LINE_ALREADY_MATCHED", () -> group(line, a, b));
        List<BankUnseenQuery.Seen> seen = as(finance1, auth -> bankApi.seen(a, auth));
        assertThat(seen).singleElement().satisfies(s -> assertThat(s.seenOn()).isEqualTo(day(5)));

        as(gerant, auth -> cash.voidMovement(auth, a, new CashService.VoidRequest("erreur")));
        assertThat(open().total()).isEqualTo(1);
        assertThat(codes(as(gerant, auth -> periods.review(auth, lastMonth, null)).blocks())).containsExactly("BANK_UNEXPLAINED");

        UUID a2 = direct("OUT", "300", day(4), bank, null);
        group(line, a2, b);
        as(finance1, auth -> reconcile.unmatch(auth, line));
        assertThat(open().total()).isEqualTo(1);
        assertThat(owner.queryForObject("select count(*) from bank_line_part where bank_line_id = ?", Integer.class, line)).isZero();
    }

    @Test
    void createIsRefusedWhenTheMoneyIsAlreadyThere_unlessThePersonConfirms() {
        statement(bank, new String[][] {{fr(5), "VIREMENT EMIS", "500,000", "", "-500,000"}});
        UUID a = direct("OUT", "500", day(20), bank, null);                         // same amount, 15 days later
        UUID line = open().items().get(0).id();
        assertThat(entered(line)).containsExactly(a);
        refused("ALREADY_ENTERED", () -> as(finance1, auth -> reconcile.createMovement(auth, line, null)));
        assertThat(balance(bank)).isEqualByComparingTo("-500");
        var created = as(finance1, auth -> reconcile.createMovement(auth, line,
                new CreateRequest(null, null, null, "Autre virement", null, true)));
        assertThat(created.status()).isEqualTo("MATCHED");
        assertThat(balance(bank)).isEqualByComparingTo("-1000");
        assertThat(owner.queryForObject("select count(*) from event_log where entity_id = ? and action = 'BANK_LINE_NOT_ENTERED_CONFIRMED'",
                Integer.class, line)).isEqualTo(1);
    }

    @Test
    void twoPeopleLinkTheSamePayment_onlyOnePasses() throws Exception {
        statement(bank, new String[][] {
                {fr(5), "CHEQUE", "250,000", "", "-250,000"},
                {fr(6), "VIREMENT GROUPE", "350,000", "", "-600,000"}});
        UUID x = direct("OUT", "250", day(5), bank, null);
        UUID y = direct("OUT", "100", day(5), bank, null);
        UUID alone = lineOf("CHEQUE");
        UUID grouped = lineOf("VIREMENT GROUPE");
        List<String> results = atTheSameMoment(
                () -> as(finance1, auth -> reconcile.match(auth, alone, new MatchRequest(x))),
                () -> as(finance2, auth -> reconcile.matchGroup(auth, grouped, new MatchGroupRequest(List.of(x, y)))));
        assertThat(results).containsOnlyOnce("ok");
        assertThat(owner.queryForObject("select count(*) from bank_seen where movement_id = ?", Integer.class, x)).isEqualTo(1);
    }

    @Test
    void aTransferBetweenTwoBanks_isSeenOnBothStatements() {
        UUID second = bankAccount("BQ-2");
        UUID t = direct("TRANSFER", "800", day(5), bank, second);
        assertThat(statement(bank, new String[][] {{fr(5), "VIREMENT EMIS", "800,000", "", "-800,000"}}).matched()).isEqualTo(1);
        assertThat(statement(second, new String[][] {{fr(6), "VIREMENT RECU", "", "800,000", "800,000"}}).matched()).isEqualTo(1);
        List<BankUnseenQuery.Seen> seen = as(finance1, auth -> bankApi.seen(t, auth));
        assertThat(seen).extracting(BankUnseenQuery.Seen::seenOn).containsExactlyInAnyOrder(day(5), day(6));
    }

    // ---- paid in HYDRA, absent from the bank ----

    @Test
    void whatTheStatementDoesNotShow_isListed_butDoesNotBlockTheMonth() {
        direct("IN", "900", day(2), null, bank);                                    // on the statement: linked by the import
        direct("OUT", "75", day(5), bank, null);
        direct("OUT", "60", day(25), bank, null);                                   // after the statement: not known yet
        UUID wrong = posted("OUT", "33", day(6), bank, null);
        as(gerant, auth -> ledger.reverse(wrong, new CorrectionService.ReverseRequest("erreur"), auth));
        statement(bank, new String[][] {
                {fr(2), "VIR RECU", "", "900,000", "900,000"},
                {fr(20), "FRAIS", "5,000", "", "895,000"}});
        for (BankLineQuery.LineRow l : open().items()) as(finance1, auth -> reconcile.createMovement(auth, l.id(), null));
        BankUnseenQuery.Page page = unseen(finance1);
        assertThat(page.items()).singleElement().satisfies(r -> assertThat(r.amount()).isEqualByComparingTo("-75"));
        assertThat(page.totalAmount()).isEqualByComparingTo("-75");
        assertThat(as(finance1, auth -> bankApi.exportUnseen(null, null, null, null, auth)).getBody()).isNotEmpty();
        var review = as(gerant, auth -> periods.review(auth, lastMonth, null));
        assertThat(codes(review.warnings())).contains("NOT_AT_BANK");
        assertThat(codes(review.blocks())).isEmpty();
        assertThat(as(gerant, auth -> periods.close(auth, new CloseRequest(lastMonth, null))).closed()).isTrue();
    }

    @Test
    void whoMayNotReconcile_isRefused_andTheSiteDoesNotSeeABankPayment() {
        UUID payment = direct("OUT", "75", day(5), bank, null);
        assertThatThrownBy(() -> unseen(chef)).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> as(chef, auth -> bankApi.exportUnseen(null, null, null, null, auth))).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> as(chef, auth -> bankApi.alreadyEntered(payment, auth))).isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> as(chef, auth -> bankApi.matchGroup(payment, null, auth))).isInstanceOf(AccessDeniedException.class);
        List<BankUnseenQuery.Seen> seen = as(chef, auth -> bankApi.seen(payment, auth));
        assertThat(seen).isEmpty();
    }

    // ---- the month must be over ----

    @Test
    void theCurrentMonth_isNotClosed_exceptByTheGerantWithAReason() {
        Person direction = person("Direction", false, "DIRECTION");
        String now = YearMonth.now().toString();
        refused("MONTH_NOT_OVER", () -> as(direction, auth -> periods.close(auth, new CloseRequest(now, null, "pressé"))));
        refused("MONTH_NOT_OVER", () -> as(gerant, auth -> periods.close(auth, new CloseRequest(now, null))));
        assertThat(as(gerant, auth -> periods.close(auth, new CloseRequest(now, null, "départ du comptable"))).closed()).isTrue();
    }

    // ---- count first, then read the balance ----

    @Test
    void theHolderDoesNotReadTheBalance_whenTheCountIsDue() {
        direct("IN", "1000", LocalDate.now(), null, box);
        as(gerant, auth -> counts.configure(auth, box, new BoxSettings(new BigDecimal("1500"), 7)));
        assertThat(read(chef).balance()).isEqualByComparingTo("1000");
        owner.update("update cash_pot set count_since = now() - interval '10 days' where id = ?", box);

        BalanceResponse hidden = read(chef);
        assertThat(hidden.hidden()).isTrue();
        assertThat(hidden.balance()).isNull();
        assertThat(hidden.real()).isNull();
        var state = as(chef, auth -> counts.box(auth, box));
        assertThat(state.balanceHidden()).isTrue();
        assertThat(state.balance()).isNull();
        assertThat(state.toRefill()).isNull();
        assertThatThrownBy(() -> as(chef, auth -> cash.requireSufficientBalance(box, org, new BigDecimal("99999"), false)))
                .hasMessageContaining("comptez d'abord").hasMessageNotContaining("disponibles");
        assertThat(read(gerant).balance()).isEqualByComparingTo("1000");
        assertThat(read(finance1).balance()).isEqualByComparingTo("1000");

        as(chef, auth -> counts.count(auth, box, total("1000")));
        assertThat(read(chef).balance()).isEqualByComparingTo("1000");
    }

    @Test
    void aSurpriseCount_hidesTheBalanceFromWhoCounts_andTellsTheHolderNothing() {
        direct("IN", "1000", LocalDate.now(), null, box);
        as(gerant, auth -> counts.askSurprise(auth, box, new SurpriseRequest(finance2.id(), null)));
        assertThat(read(finance2).hidden()).isTrue();
        assertThat(read(finance2).balance()).isNull();
        assertThat(read(chef).hidden()).isFalse();
        assertThat(read(chef).balance()).isEqualByComparingTo("1000");
    }

    // ---- helpers ----

    private LocalDate day(int d) {
        return m.plusDays(d - 1L);
    }

    private String fr(int d) {
        return day(d).format(FR);
    }

    private UUID bankAccount(String name) {
        return owner.queryForObject("""
                insert into cash_pot (org_id, type, name, bank_name, currency, active) values (?, 'BANK', ?, 'Banque A', 'TND', true) returning id
                """, UUID.class, org, name);
    }

    private BankImportService.ImportResponse statement(UUID account, String[][] lines) {
        StringBuilder b = new StringBuilder("Date;Libellé;Débit;Crédit;Solde\n");
        for (String[] l : lines) b.append(String.join(";", l)).append('\n');
        return as(finance1, auth -> imports.importFile(auth, account, b.toString().getBytes(StandardCharsets.UTF_8), "releve.csv", null));
    }

    private BankLineQuery.LinePage open() {
        return as(finance1, auth -> bankApi.lines(null, null, null, null, null, null, 0, 50, auth));
    }

    private UUID lineOf(String label) {
        return open().items().stream().filter(l -> l.label().equals(label)).findFirst().orElseThrow().id();
    }

    private List<UUID> entered(UUID line) {
        List<BankMatcher.Proposal> found = as(finance1, auth -> bankApi.alreadyEntered(line, auth));
        return found.stream().map(BankMatcher.Proposal::movementId).toList();
    }

    private BankReconcileService.LineResult group(UUID line, UUID... movements) {
        return as(finance1, auth -> bankApi.matchGroup(line, new MatchGroupRequest(List.of(movements)), auth));
    }

    private BankUnseenQuery.Page unseen(Person p) {
        return as(p, auth -> bankApi.unseen(null, null, null, null, 0, 50, auth));
    }

    private BalanceResponse read(Person p) {
        return as(p, auth -> cashApi.balance(box, auth)).getBody();
    }

    private BigDecimal balance(UUID pot) {
        return as(gerant, auth -> cash.balance(auth, pot)).balance();
    }

    private static List<String> codes(List<Check> checks) {
        return checks.stream().map(Check::code).toList();
    }

    private static CountRequest total(String amount) {
        return new CountRequest(null, new BigDecimal(amount), null, null);
    }

    /** Already in the books: written directly, like an opening entry. */
    private UUID direct(String type, String amount, LocalDate day, UUID from, UUID to) {
        return owner.queryForObject("""
                insert into cash_movement (org_id, movement_type, amount, currency, movement_date, from_pot_id, to_pot_id,
                  status, created_by, money_kind) values (?, ?, ?, 'TND', ?, ?, ?, 'POSTED', ?, ?) returning id
                """, UUID.class, org, type, new BigDecimal(amount), day, from, to, gerant.id(),
                "TRANSFER".equals(type) ? "INTERNAL" : "REAL");
    }

    /** Written by a treasurer, posted by the gérant. */
    private UUID posted(String type, String amount, LocalDate day, UUID from, UUID to) {
        UUID id = as(finance1, auth -> cash.createMovement(auth, new CreateMovementRequest(type, new BigDecimal(amount), day,
                from, to, null, null, "Test V1.10", null, null, null, null, null, null, null, null, null, null, null, null,
                null)).id());
        as(gerant, auth -> cash.postMovement(auth, id, true));
        return id;
    }

    /** Pays a part of the invoice by bank transfer; the gérant goes through every step of the visa. */
    private UUID pay(UUID invoice, String amount, LocalDate day) {
        UUID paid = as(finance1, auth -> operations.save(auth, new OperationService.Request(UUID.randomUUID(), "OUT", true, null, new BigDecimal(amount), day, bank,
                null, null, null, invoice, null, "Test V1.10", null, null, null, null, null, null, null, null, "VIREMENT", null, null))).id();
        UUID visa = owner.queryForObject("select process_instance_id from cash_movement where id = ?", UUID.class, paid);
        for (int i = 0; i < 3; i++) {
            UUID step = owner.queryForObject("""
                    select id from process_step_instance where instance_id = ? and status = 'PENDING' order by step_order limit 1
                    """, UUID.class, visa);
            as(gerant, auth -> visas.completeStep(auth, visa, step, new ProcessService.CompleteStepRequest("ok", null)));
        }
        return paid;
    }

    private static void refused(String code, org.assertj.core.api.ThrowableAssert.ThrowingCallable call) {
        assertThatThrownBy(call).extracting("code").isEqualTo(code);
    }

    /** Runs both calls together; « ok » or the kind of refusal of each. */
    private static List<String> atTheSameMoment(Callable<?> one, Callable<?> two) throws Exception {
        CountDownLatch start = new CountDownLatch(1);
        try (var pool = Executors.newFixedThreadPool(2)) {
            Future<?> a = pool.submit(() -> { start.await(); return one.call(); });
            Future<?> b = pool.submit(() -> { start.await(); return two.call(); });
            start.countDown();
            return List.of(outcome(a), outcome(b));
        }
    }

    private static String outcome(Future<?> f) throws InterruptedException {
        try {
            f.get();
            return "ok";
        } catch (ExecutionException e) {
            return e.getCause().getClass().getSimpleName();
        }
    }

    private Person person(String name, boolean isOwner, String role) {
        String email = "v110." + UUID.randomUUID() + "@hydra.test";
        UUID id = owner.queryForObject("""
                insert into app_user (org_id, email, password_hash, full_name, is_owner, is_active)
                values (?, ?, 'x', ?, ?, true) returning id
                """, UUID.class, org, email, name, isOwner);
        if (role != null) {
            owner.update("insert into user_role (user_id, role_id) select ?, r.id from role r where r.org_id is null and r.code = ?",
                    id, role);
        }
        if (project != null) {
            owner.update("insert into project_member (project_id, user_id, project_role) values (?, ?, 'ENGINEER')", project, id);
        }
        return new Person(id, email);
    }

    private <T> T as(Person p, Function<Authentication, T> call) {
        Authentication auth = new UsernamePasswordAuthenticationToken(p.email(), null,
                logins.loadUserByUsername(p.email()).getAuthorities());
        SecurityContextHolder.getContext().setAuthentication(auth);
        try {
            return TenantContext.callAs(org, p.id(), () -> call.apply(auth));
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
