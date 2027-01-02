package tn.hydra.home;

import tn.hydra.machine.MachineQuery;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.auth.phone.PhoneSilence;
import tn.hydra.auth.phone.PhoneStates;
import tn.hydra.cash.alert.AlertQuery;
import tn.hydra.cash.bank.BankLineQuery;
import tn.hydra.cash.count.HeldMoney;
import tn.hydra.cash.voucher.VoucherQuery;
import tn.hydra.check.CheckQuery;
import tn.hydra.field.MyTicketsQuery;
import tn.hydra.period.PeriodCloseService;
import tn.hydra.cost.CostQuery;
import tn.hydra.opening.StartingBalanceQuery;
import tn.hydra.process.BlockersQuery;
import tn.hydra.process.MyActionsService;
import tn.hydra.letter.LetterHome;
import tn.hydra.letter.LetterQuery;
import tn.hydra.letter.dated.DatedPapers;
import tn.hydra.letter.RemindHome;
import tn.hydra.market.MarketQuery;
import tn.hydra.market.claim.ClaimHome;
import tn.hydra.market.delay.DelayHome;
import tn.hydra.quality.site.SiteTestHome;
import tn.hydra.security.FolderDefaults;
import tn.hydra.start.CompanyStartService;
import tn.hydra.subcontract.SubcontractHome;
import tn.hydra.cash.payable.PayableQuery;
import tn.hydra.purchase.FactureQuery;
import tn.hydra.purchase.PurchaseOrderListService;
import tn.hydra.purchase.delivery.DeliveryHome;
import tn.hydra.stock.FuelExitQuery;
import tn.hydra.purchase.price.ToPriceQuery;
import tn.hydra.ticket.TicketService;
import tn.hydra.trial.TroubleService;
import tn.hydra.voice.VoicePrivate;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * T19 (D155) « À faire aujourd'hui »: what waits for this person, one line per kind of work, late first.
 * <p>Two rules. A line exists only with the right to do the work AND to open its list. Its number is the total of that
 * list, asked to the query of the list itself, so the home page never says something else than the page behind it.
 * The screen has the French words and the addresses; here are only codes.
 */
@Service
public class HomeQuery {

    /**
     * code: kind of work. late: how many of them are late. oldest: since when, or the oldest due date. target: what to open
     * when there is one item only; stepInstanceId and instanceId: the same for an approval.
     */
    public record Line(String code, long count, long late, LocalDate oldest, String target, UUID stepInstanceId, UUID instanceId) {}

    public record Site(UUID id, String name) {}

    /** money, alerts (T29): absent without CASH_READ; sites: given instead of it, to who may open chantiers. */
    /** othersWatch: for the gérant, how many money alerts another person repairs (T29 shows him the red ones only). */
    /** tickets (T56): my cash tickets and the boxes I hold; absent for who has neither. */
    /** start (T157): « Mise en route », for who holds the settings, until the six lines are answered. */
    public record Home(List<Line> lines, HomeMoneyQuery.Money money, List<Site> sites, List<AlertQuery.HomeAlert> alerts, int othersWatch,
                       MyTicketsQuery.Mine tickets, CompanyStartService.Progress start) {}

    /** What matters first among lines equally late: decide, money I hold, redo, pay, bank, receive, check, the rest. */
    static final List<String> ORDER = List.of("CASH_MOVEMENT", "ROLE_TO_NAME", "PURCHASE_ORDER", "SITE_REQUEST", "SITE_NEED", "VOICE", "VOICE_REPLY", "BANK_APPROVAL", "MONEY_CHECK", "MONEY_REQUEST", "PARTY_RIB", "PAY_ACCOUNT", "CASH_GAP",
            "CASH_TRANSIT", "CASH_COUNT", "BOX_LEFT", "CASH_SIGN", "CASH_TO_FIX", "ORDER_TO_FIX", "NEED_WHY", "BILL_ISSUE", "BILL_FILE", "INVOICE_LATE", "INVOICE_WEEK", "BANK",
            "BANK_LINE", "BANK_REVIEW", "DELIVERY", "DELIVERY_CONFIRM", "DELIVERY_GAP", "DELIVERY_SURPLUS", "DELIVERY_BACK", "FUEL_EXIT", "SUB_START", "SUB_RETENTION", "SUB_ATTACHMENT", "SUB_CONTESTED", "SUB_DECIDE", "SUB_DAYS", "SUB_INVOICE", "ORDER_RESERVES", "CONTRACT_DELAY", "STOP_TODO", "MONEY_TO_CLAIM", "EXTRA_PRICE", "REMIND", "PAPER_ENDS", "LETTER_ANSWER", "LETTER_CHASE", "MARKET_CHECK", "CHECK_GAP", "START_CHECK", "SITE_ENTRY", "MACHINE_DOWN", "PHONE_STUCK", "PHONE_SILENT", "SOUND_STUCK", "TROUBLE", "SITE_TEST_CHECK", "SITE_TEST_BACK", "SITE_TEST_RESULT", "TICKET_FREE", "MY_TICKETS", "TICKET", "INVOICE_DRAFT", "MONTH", "VOUCHER");

    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    private final ToPriceQuery toPrice;
    private final DeliveryHome arrived;
    private final MachineQuery machines;
    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final MyActionsService actions;
    private final FactureQuery invoices;
    private final PayableQuery owed;
    private final BankLineQuery bank;
    private final PurchaseOrderListService orders;
    private final TicketService tickets;
    private final VoucherQuery vouchers;
    private final PeriodCloseService periods;
    private final HomeMoneyQuery money;
    private final AlertQuery alerts;
    private final SubcontractHome subcontracts;
    private final MarketQuery markets;
    private final DelayHome delays;
    private final LetterHome letters;
    private final ClaimHome claims;
    private final SiteTestHome siteTests;
    private final CheckQuery checks;
    private final HeldMoney held;
    private final BlockersQuery blockers;
    private final CostQuery costs;
    private final MyTicketsQuery myCash;
    private final StartingBalanceQuery starts;
    private final PhoneSilence phones;
    private final PhoneStates phoneStates;
    private final CompanyStartService companyStart;
    private final TroubleService troubles;
    private final VoicePrivate sounds;
    private final DatedPapers papers;
    private final FolderDefaults folders;
    private final FuelExitQuery fuel;

    public HomeQuery(MachineQuery machines, ToPriceQuery toPrice, DeliveryHome arrived, JdbcTemplate jdbc, AppUserRepository users, MyActionsService actions, FactureQuery invoices, PayableQuery owed, BankLineQuery bank,
                     PurchaseOrderListService orders, TicketService tickets, VoucherQuery vouchers, PeriodCloseService periods,
                     HomeMoneyQuery money, AlertQuery alerts, SubcontractHome subcontracts, MarketQuery markets, DelayHome delays, LetterHome letters, ClaimHome claims, SiteTestHome siteTests, CheckQuery checks, HeldMoney held,
                     BlockersQuery blockers, CostQuery costs, MyTicketsQuery myCash, StartingBalanceQuery starts, PhoneSilence phones, PhoneStates phoneStates, CompanyStartService companyStart, TroubleService troubles, VoicePrivate sounds, DatedPapers papers, FolderDefaults folders, FuelExitQuery fuel) {
        this.fuel = fuel;
        this.folders = folders;
        this.papers = papers;
        this.sounds = sounds;
        this.troubles = troubles;
        this.companyStart = companyStart;
        this.machines = machines;
        this.arrived = arrived;
        this.phones = phones;
        this.phoneStates = phoneStates;
        this.starts = starts;
        this.blockers = blockers;
        this.costs = costs;
        this.myCash = myCash;
        this.held = held;
        this.checks = checks;
        this.markets = markets;
        this.delays = delays;
        this.letters = letters;
        this.claims = claims;
        this.siteTests = siteTests;
        this.subcontracts = subcontracts;
        this.jdbc = jdbc;
        this.users = users;
        this.actions = actions;
        this.invoices = invoices;
        this.owed = owed;
        this.bank = bank;
        this.orders = orders;
        this.tickets = tickets;
        this.vouchers = vouchers;
        this.periods = periods;
        this.money = money;
        this.alerts = alerts;
        this.toPrice = toPrice;
    }

    @Transactional(readOnly = true)
    public Home read(Authentication auth) {
        AppUser me = users.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
        List<Line> lines = new ArrayList<>();
        waiting(auth, lines);
        PayableQuery.Soon toPay = can(auth, "CASH_SUBMIT") ? payable(me, lines) : null;
        if (can(auth, "BANK_RECONCILE")) bankLines(auth, lines);
        if (can(auth, "STOCK_MOVE")) deliveries(auth, me, lines);
        for (DeliveryHome.Todo t : arrived.todo(me, can(auth, "STOCK_CONFIRM"), can(auth, "PURCHASE_WRITE"), can(auth, "STOCK_MOVE"))) add(lines, t.code(), t.count(), 0, t.oldest(), text(t.target()));   // T143
        if (can(auth, "STOCK_MOVE")) {                                                  // T444
            FuelExitQuery.Todo left = fuel.todo(me);
            add(lines, "FUEL_EXIT", left.count(), 0, left.oldest(), null);
        }
        if (can(auth, "INVOICE_READ") && can(auth, "INVOICE_WRITE")) drafts(me, lines);
        if (can(auth, "PURCHASE_READ") && can(auth, "PURCHASE_WRITE")) withoutPrice(me, lines);
        if (can(auth, "COST_ASSIGN") && can(auth, "COST_READ")) {                    // T60: an expense without a lot makes each margin wrong
            add(lines, "TO_CLASS", costs.count(me, new CostQuery.Filter(null, "TODO", null, null, null, null)), 0, null, null);
        }
        TroubleService.Todo trouble = troubles.todo(me);                                // T189
        add(lines, "TROUBLE", trouble.count(), 0, trouble.oldest(), null);
        VoicePrivate.Stuck stuckSounds = sounds.stuck(me);                              // T197: one breakdown is one line, until he has read it
        if (!stuckSounds.seen()) add(lines, "SOUND_STUCK", stuckSounds.count(), 0, stuckSounds.since(), null);
        BlockersQuery.Stuck stuck = blockers.stuck(me);                              // T60: target = how many nobody can do
        if (stuck != null) add(lines, "STUCK", stuck.count(), stuck.late(), day(stuck.oldest()), Long.toString(stuck.nobody()));
        if (folders.waits(me)) add(lines, "FOLDER_RIGHTS", 1, 0, null, null);                 // T303
        if (can(auth, "TICKET_READ")) myTickets(auth, lines);
        if (can(auth, "TICKET_READ") && can(auth, "TICKET_ASSIGN")) freeTickets(auth, lines);
        if (can(auth, "SUBCONTRACT_VALIDATE")) {
            for (SubcontractHome.Todo t : subcontracts.todo(me)) add(lines, t.code(), t.count(), 0, t.oldest(), text(t.target()));
        }
        if (can(auth, "MARKET_READ") && can(auth, "MARKET_WRITE")) {                 // T40: a market overrun, or more billed than laid
            List<UUID> check = markets.toCheck(me);
            add(lines, "MARKET_CHECK", check.size(), 0, null, check.size() == 1 ? text(check.getFirst()) : null);
            for (DelayHome.Todo t : delays.todo(me)) add(lines, t.code(), t.count(), t.late(), t.oldest(), text(t.target()));    // T94
        }
        if (can(auth, "MARKET_READ") && (can(auth, "MARKET_WRITE") || can(auth, "CASH_DRAFT"))) {     // R-54-12
            ClaimHome.Todo t = claims.todo(me);
            add(lines, "MONEY_TO_CLAIM", t.count(), t.late(), null, text(t.target()));
            ClaimHome.Todo extra = claims.extraToPrice(me);                          // T122: written on the site, without a price
            add(lines, "EXTRA_PRICE", extra.count(), extra.late(), null, text(extra.target()));
        }
        if (can(auth, LetterQuery.READ) && can(auth, LetterQuery.WRITE)) {
            for (LetterHome.Todo t : letters.todo(me)) add(lines, t.code(), t.count(), t.late(), t.oldest(), text(t.target()));           // T95
        }
        if (can(auth, LetterQuery.READ) && can(auth, LetterQuery.WRITE)) {
            DatedPapers.Todo t = papers.todo(me);
            add(lines, "PAPER_ENDS", t.count(), t.late(), t.oldest(), null);                                                              // T238
        }
        if (can(auth, LetterQuery.WRITE) || can(auth, "PURCHASE_WRITE") || can(auth, "SUBCONTRACT_WRITE")) {
            RemindHome.Todo again = letters.reminders(me);                                                                                 // T191
            if (again != null) add(lines, "REMIND", again.count(), 0, again.oldest(), again.target());
        }
        if (can(auth, "MACHINE_REPAIR")) {
            MachineQuery.Todo t = machines.todo(me);
            add(lines, "MACHINE_DOWN", t.count(), 0, t.oldest(), text(t.target()));                              // T171
        }
        if (can(auth, "TEST_NOTE")) {
            for (SiteTestHome.Todo t : siteTests.todo(me)) add(lines, t.code(), t.count(), t.late(), t.oldest(), text(t.target()));     // T123
        }
        if (can(auth, "CASH_READ")) add(lines, "CHECK_GAP", checks.toSettle(me), 0, null, null);       // T38: two proofs that disagree
        StartingBalanceQuery.Waiting start = starts.waiting(me);                     // T118: a balance from before HYDRA, never compared with a paper
        add(lines, "START_CHECK", start.count(), 0, start.oldest(), null);
        if (can(auth, "CASH_POT_MANAGE") && can(auth, "CASH_READ")) {                // T37 A11: the holder has no account any more
            List<UUID> left = held.leftBoxes(me);
            add(lines, "BOX_LEFT", left.size(), 0, null, left.size() == 1 ? text(left.getFirst()) : null);
        }
        if (can(auth, "USER_UPDATE") && can(auth, "ORG_SETTINGS")) {                 // T146: what was typed on site may still be on them
            List<PhoneSilence.Quiet> quiet = phones.quiet(me.getOrgId());
            add(lines, "PHONE_SILENT", quiet.size(), 0, quiet.isEmpty() ? null : quiet.getFirst().lastDay(), null);
            List<LocalDate> unsent = phoneStates.stuck(me.getOrgId());                 // T408: the phone itself says that something does not leave
            add(lines, "PHONE_STUCK", unsent.size(), 0, unsent.isEmpty() ? null : unsent.getFirst(), null);
        }
        if (can(auth, "PERIOD_CLOSE") && can(auth, "CASH_READ")) lastMonth(auth, me, lines);
        if (can(auth, "CASH_SUBMIT") && can(auth, "CASH_READ")) incompleteVouchers(me, lines);
        lines.sort(Comparator.comparing((Line l) -> l.late() == 0).thenComparing(l -> rank(l.code())));

        boolean readsMoney = can(auth, "CASH_READ");
        AlertQuery.HomeWatch watch = readsMoney ? alerts.home(auth, me, lines.stream().anyMatch(l -> "CASH_COUNT".equals(l.code()))) : null;
        return new Home(lines, readsMoney ? money.read(auth, me, toPay == null ? null : toPay.late().left().add(toPay.week().left()), toPay == null ? null : toPay.all().left()) : null,
                !readsMoney && can(auth, "PROJECT_READ") ? sites(me) : null,
                watch == null ? null : watch.alerts(), watch == null ? 0 : watch.others(),
                can(auth, "FIELD_CREATE") ? myCash.read(auth, me).orElse(null) : null, can(auth, "ORG_SETTINGS") ? companyStart.progress(me) : null);
    }

    /** The lines of « Mes actions ». Who explains the bank gets one line for all its lines, not a second one for the old ones. */
    private void waiting(Authentication auth, List<Line> lines) {
        boolean bankLine = can(auth, "BANK_RECONCILE");
        for (MyActionsService.Group g : actions.groups(auth)) {
            if (bankLine && "BANK_LINE".equals(g.type()) || "PROBLEM".equals(g.type()) || "SUB_ATTACHMENT".equals(g.type())) continue;   // T289: the problems keep their two lines, mine and without anybody; T366: the subcontractors say their own
            lines.add(new Line(g.type(), g.count(), g.late(), day(g.oldest()), text(g.subjectId()), g.stepInstanceId(), g.instanceId()));
        }
    }

    private PayableQuery.Soon payable(AppUser me, List<Line> lines) {
        PayableQuery.Soon s = owed.soon(me, "CASH_SUBMIT");
        add(lines, "INVOICE_LATE", s.late().count(), s.late().count(), s.late().oldest(), null);
        add(lines, "INVOICE_WEEK", s.week().count(), 0, s.week().oldest(), null);
        return s;
    }

    private void bankLines(Authentication auth, List<Line> lines) {
        long all = bank.list(auth, new BankLineQuery.Filter(null, null, null, null, null, null), 0, 1).total();
        long old = all == 0 ? 0 : bank.list(auth, new BankLineQuery.Filter(null, null, "OVER_90", null, null, null), 0, 1).total();
        add(lines, "BANK", all, old, null, null);
    }

    private void deliveries(Authentication auth, AppUser me, List<Line> lines) {
        PurchaseOrderListService.ToReceive r = orders.toReceive(me, can(auth, "PURCHASE_READ"));
        add(lines, "DELIVERY", r.count(), r.late(), r.oldest(), text(r.onlyId()));
    }

    private void drafts(AppUser me, List<Line> lines) {
        FactureQuery.Filter drafts = new FactureQuery.Filter(null, null, "DRAFT", null, null, null, null, false);
        long count = invoices.count(me, "INVOICE_READ", drafts);
        add(lines, "INVOICE_DRAFT", count, 0, null, count == 1 ? text(invoices.list(me, "INVOICE_READ", drafts, 0, 1).items().getFirst().id()) : null);
    }

    /** T37 A8: delivered, no price, not invoiced. Never late: nothing says by when. */
    private void withoutPrice(AppUser me, List<Line> lines) {
        ToPriceQuery.Waiting w = toPrice.waiting(me);
        add(lines, "TO_PRICE", w.count(), 0, w.oldest(), null);
    }

    private void myTickets(Authentication auth, List<Line> lines) {
        long mine = tickets.search(auth, null, null, "ACTIVE", true, false, null, 0, 1).total();
        long late = mine == 0 ? 0 : tickets.search(auth, null, null, "ACTIVE", true, true, null, 0, 1).total();
        add(lines, "MY_TICKETS", mine, late, null, null);
    }

    /** T111: reported on a site and nobody has it yet, for who may give it to somebody. */
    private void freeTickets(Authentication auth, List<Line> lines) {
        long free = tickets.search(auth, null, null, "FREE", false, false, null, 0, 1).total();
        long late = free == 0 ? 0 : tickets.search(auth, null, null, "FREE", false, true, null, 0, 1).total();
        add(lines, "TICKET_FREE", free, late, null, null);
    }

    /** The month before this one, when money moved in it and the company has not closed it. */
    private void lastMonth(Authentication auth, AppUser me, List<Line> lines) {
        YearMonth last = YearMonth.now(TUNIS).minusMonths(1);
        boolean moved = Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from cash_movement where org_id = ? and status = 'POSTED' and movement_date >= ? and movement_date <= ?)
                """, Boolean.class, me.getOrgId(), last.atDay(1), last.atEndOfMonth()));
        if (moved && !periods.year(auth, last.getYear(), null).get(last.getMonthValue() - 1).closed()) {
            add(lines, "MONTH", 1, 0, null, last.toString());
        }
    }

    private void incompleteVouchers(AppUser me, List<Line> lines) {
        add(lines, "VOUCHER", vouchers.count(me, new VoucherQuery.Filter("TODO", null, null, null, null, null, null)), 0, null, null);
    }

    private List<Site> sites(AppUser me) {
        return jdbc.query("""
                select p.id, p.name from project p
                 where p.org_id = ? and p.kind = 'CHANTIER' and p.status = 'ACTIF' and hydra_sees_project(p.id, ?, 'PROJECT_READ')
                 order by p.name limit 5
                """, (rs, i) -> new Site(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId(), me.getId());
    }

    private static void add(List<Line> lines, String code, long count, long late, LocalDate oldest, String target) {
        if (count > 0) lines.add(new Line(code, count, late, oldest, target, null, null));
    }

    /** A kind that is not in ORDER comes after the others: « À valoriser » (TO_PRICE) can wait. */
    static int rank(String code) {
        int i = ORDER.indexOf(code);
        return i < 0 ? ORDER.size() : i;
    }

    private static boolean can(Authentication auth, String permission) {
        return auth.getAuthorities().stream().anyMatch(a -> ("PERM_" + permission).equals(a.getAuthority()));
    }

    private static LocalDate day(Instant t) {
        return t == null ? null : LocalDate.ofInstant(t, TUNIS);
    }

    private static String text(UUID id) {
        return id == null ? null : id.toString();
    }
}
