package tn.hydra.start;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.circuit.PayCircuit;
import tn.hydra.cash.circuit.PayCircuits;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlRules;
import tn.hydra.process.chain.CompanySize;
import tn.hydra.process.chain.SizeCircuits;
import tn.hydra.notice.MorningOffer;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** T157 (docs/modules/platform/mise-en-route.md): « Mise en route », six lines for a company that starts, and one press for its size. */
@Service
public class CompanyStartService {

    public enum Is { TODO, DONE, SKIPPED }

    public record Mark(String reason, String by, LocalDate on) {}

    /** ready: how many are there already (people, accounts, chantiers, contracts, suppliers). mark: why there is nothing to do. */
    public record Line(StartItem code, Is state, List<CompanyStartQuery.Need> needs, int ready, boolean maySkip, Mark mark) {}

    /** What a size writes. orders, requests: levels in order; pay: the circuit of the payments; reasons: the controls that ask a reason. */
    public record Size(String code, String label, String help, List<CompanyStartQuery.Holder> roles, List<CompanySize.Level> orders, List<CompanySize.Level> requests,
                       List<PayCircuits.Row> pay, List<String> reasons) {}

    /** chosen: the size in place. kept: controls set by hand, that a press does not change. replaced: what a press writes again although somebody changed it. */
    public record Page(List<Line> lines, int done, String chosen, List<Size> sizes, List<String> kept, List<String> replaced, Mark rates, boolean onHome, boolean simpleMenu, Morning morning) {}

    /** T346 (ME-10): the morning e-mail. ASK: nobody answered yet. */
    public enum Morning { ASK, ON, OFF }

    /** For the home page. */
    public record Progress(int done, int total) {}

    private static final Set<String> SAID = Set.of("RATES", "PAGE", "MENU_ALL", "MORNING");

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final CompanyStartQuery query;
    private final SizeCircuits orders;
    private final PayCircuits payments;
    private final ControlRules controls;
    private final EventLogService audit;
    private final MorningOffer mornings;

    public CompanyStartService(JdbcTemplate jdbc, AppUserRepository users, CompanyStartQuery query, SizeCircuits orders, PayCircuits payments, ControlRules controls, EventLogService audit, MorningOffer mornings) {
        this.mornings = mornings;
        this.jdbc = jdbc;
        this.users = users;
        this.query = query;
        this.orders = orders;
        this.payments = payments;
        this.controls = controls;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Page page(Authentication auth) {
        AppUser me = me(auth);
        UUID org = me.getOrgId();
        Map<String, Mark> marks = marks(org);
        List<Line> lines = lines(org, marks);
        SizePlan now = query.plan(org);
        List<Size> sizes = Arrays.stream(SizePlan.values()).map(p -> new Size(p.size.name(), p.size.label, p.size.help, query.holders(org, p), p.size.levels, p.size.requests,
                rows(p), p.reasons.stream().map(c -> label(me, c)).toList())).toList();
        return new Page(lines, done(lines), now == null ? null : now.size.name(), sizes, byHand(me, now).stream().map(ControlRules.Setting::label).toList(), replaced(auth, now), marks.get("RATES"),
                !marks.containsKey("PAGE"), !marks.containsKey("MENU_ALL"), morning(org, marks));
    }

    private Morning morning(UUID org, Map<String, Mark> marks) {
        Boolean on = mornings.on(org);
        return Boolean.TRUE.equals(on) ? Morning.ON : on != null || marks.containsKey("MORNING") ? Morning.OFF : Morning.ASK;
    }

    /** One press turns the morning e-mail on for the company; « Pas maintenant » is the mark MORNING. */
    @Transactional
    public Page morning(Authentication auth) {
        mornings.turnOn(me(auth));
        return page(auth);
    }

    /** null: finished, or put away by a person. */
    @Transactional(readOnly = true)
    public Progress progress(AppUser me) {
        Map<String, Mark> marks = marks(me.getOrgId());
        if (marks.containsKey("PAGE")) return null;
        List<Line> lines = lines(me.getOrgId(), marks);
        int done = done(lines);
        return done == lines.size() ? null : new Progress(done, lines.size());
    }

    /** One press (ME-5). Requests that run keep their circuit (D244); a control set by hand is kept. */
    @Transactional
    public Page choose(Authentication auth, String code) {
        AppUser me = me(auth);
        SizePlan plan = SizePlan.of(code);
        if (plan == null) throw new BadRequestException("SIZE_UNKNOWN", "Choisissez Petite, Moyenne ou Structurée.");
        SizePlan before = query.plan(me.getOrgId());
        List<Control> hand = byHand(me, before).stream().map(ControlRules.Setting::code).toList();
        orders.choose(auth, new SizeCircuits.Choice(plan.size.name(), null, null, null, null));
        payments.choose(auth, new PayCircuits.Choice(plan.pay.name(), plan.financeUpTo, plan.ownerAbove));
        Map<Control, Control.Mode> modes = plan.modes();
        for (ControlRules.Setting s : controls.settings(me)) {
            if (!hand.contains(s.code()) && modes.get(s.code()) != s.mode()) controls.change(me, s.code(), modes.get(s.code()), s.fromAmount(), s.limit());
        }
        audit.log("COMPANY_SIZE_STARTED", "company_profile", me.getOrgId(), "{\"size\":\"" + plan.size + "\"}");
        return page(auth);
    }

    /** MORNING: not now, asked once. RATES: read again with the accountant, and how. PAGE: no longer on the home page. MENU_ALL: every page is a tab (D312). A line: why there is nothing to do. */
    @Transactional
    public Page mark(Authentication auth, String item, String reason) {
        AppUser me = me(auth);
        String why = reason == null ? "" : reason.trim();
        if (why.length() < 3 || why.length() > 300) throw new BadRequestException("START_REASON", "Écrivez-le en quelques mots (3 à 300 caractères).");
        if (!SAID.contains(item)) {
            StartItem line = line(item);
            if (!line.maySkip) throw new BusinessRuleException("START_NEEDED", "Cette ligne est nécessaire pour démarrer.");
            if (query.read(line, me.getOrgId()).needs().isEmpty()) throw new BusinessRuleException("START_NOT_MISSING", "Cette ligne ne manque plus : rechargez la page.");
        }
        jdbc.update("""
                insert into company_start_mark (org_id, item, reason, created_by) values (?, ?, ?, ?)
                on conflict (org_id, item) do update set reason = excluded.reason, created_by = excluded.created_by, created_at = now()
                """, me.getOrgId(), item, why, me.getId());
        audit.log("COMPANY_START_MARKED", "organization", me.getOrgId(), "{\"item\":\"" + item + "\"}");
        return page(auth);
    }

    @Transactional
    public Page unmark(Authentication auth, String item) {
        AppUser me = me(auth);
        if (!SAID.contains(item)) line(item);
        if (jdbc.update("delete from company_start_mark where org_id = ? and item = ?", me.getOrgId(), item) > 0) {
            audit.log("COMPANY_START_UNMARKED", "organization", me.getOrgId(), "{\"item\":\"" + item + "\"}");
        }
        return page(auth);
    }

    private List<Line> lines(UUID org, Map<String, Mark> marks) {
        List<Line> out = new ArrayList<>();
        for (StartItem item : StartItem.values()) {
            CompanyStartQuery.State s = query.read(item, org);
            Mark mark = item.maySkip ? marks.get(item.name()) : null;
            out.add(new Line(item, s.needs().isEmpty() ? Is.DONE : mark != null ? Is.SKIPPED : Is.TODO, s.needs(), s.ready(), item.maySkip, s.needs().isEmpty() ? null : mark));
        }
        return out;
    }

    private static int done(List<Line> lines) { return (int) lines.stream().filter(l -> l.state() != Is.TODO).count(); }

    /** Controls whose value is neither the one of the first day nor the one the size wrote: a person chose it. */
    private List<ControlRules.Setting> byHand(AppUser me, SizePlan now) {
        Map<Control, Control.Mode> written = now == null ? Map.of() : now.modes();
        return controls.settings(me).stream().filter(s -> s.mode() != s.code().firstDay() && s.mode() != written.get(s.code())).toList();
    }

    /** Levels and limits somebody typed on their own page: a press writes them again, so the screen says it before. */
    private List<String> replaced(Authentication auth, SizePlan now) {
        List<String> out = new ArrayList<>();
        SizeCircuits.Page o = orders.page(auth);
        if (o.size() != null && (now == null || !same(o.levels(), now.size.levels) || !same(o.requests(), now.size.requests) || !"HYBRID".equals(o.way()) || o.freeUpTo().intValue() != 1000)) {
            out.add("Qui décide d'une commande ou d'une demande");
        }
        PayCircuits.Page p = payments.page(auth);
        if (p.chosen() != null && (now == null || !p.chosen().equals(now.pay.name()) || p.ownerAbove().compareTo(now.ownerAbove) != 0
                || now.financeUpTo != null && p.financeUpTo().compareTo(now.financeUpTo) != 0)) {
            out.add("Qui valide un paiement");
        }
        return out;
    }

    private static boolean same(List<CompanySize.Level> a, List<CompanySize.Level> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) {
            CompanySize.Level x = a.get(i), y = b.get(i);
            if (!x.role().equals(y.role()) || (x.upTo() == null) != (y.upTo() == null) || x.upTo() != null && x.upTo().compareTo(y.upTo()) != 0) return false;
        }
        return true;
    }

    private static List<PayCircuits.Row> rows(SizePlan p) {
        var finance = p.financeUpTo == null ? p.ownerAbove : p.financeUpTo;
        return PayCircuit.parts(finance, p.ownerAbove).stream()
                .map(x -> new PayCircuits.Row(x == PayCircuit.Part.SMALL ? finance : x == PayCircuit.Part.MIDDLE ? p.ownerAbove : null, p.pay.steps(x))).toList();
    }

    private String label(AppUser me, Control c) { return controls.settings(me).stream().filter(s -> s.code() == c).findFirst().map(ControlRules.Setting::label).orElse(c.name()); }

    private Map<String, Mark> marks(UUID org) {
        Map<String, Mark> out = new HashMap<>();
        jdbc.query("""
                select m.item, m.reason, coalesce(u.full_name, u.email), (m.created_at at time zone 'Africa/Tunis')::date
                  from company_start_mark m join app_user u on u.id = m.created_by where m.org_id = ?
                """, rs -> { out.put(rs.getString(1), new Mark(rs.getString(2), rs.getString(3), rs.getObject(4, LocalDate.class))); }, org);
        return out;
    }

    private static StartItem line(String item) {
        return Arrays.stream(StartItem.values()).filter(i -> i.name().equals(item)).findFirst().orElseThrow(() -> new BadRequestException("START_ITEM", "Ligne inconnue."));
    }

    private AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user")); }
}
