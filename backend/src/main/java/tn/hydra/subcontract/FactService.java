package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.service.PaperFiling;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.subcontract.ContractDays.Added;
import tn.hydra.subcontract.ContractFacts.Fact;
import tn.hydra.subcontract.ContractFacts.Kind;
import tn.hydra.subcontract.SubcontractAccess.Header;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** T177 (docs/modules/subcontract/contrat-faits.md): the facts of a contract, typed beside the signed paper, read by a second person, frozen by the signature. */
@Service
public class FactService {

    /** now: what the paper says today, null = nobody answered. waits: it moves money and nobody read it yet. coming: an avenant whose day has not come. before: the answers that it replaced, last first. */
    public record Line(Kind kind, String label, boolean money, Fact now, String said, boolean waits, String coming, List<String> before) {}

    /** amount null: words says why it cannot be calculated. open: this amount may be proposed. proposed: it is already in « Déductions ». */
    public record Late(BigDecimal amount, String words, boolean open, boolean proposed) {}

    /** days: the end and what is left, null when the contract says nothing or is not signed. early: what was done before the signature (CF8). pay: when the money left must be paid. */
    public record Page(List<Line> facts, boolean signed, boolean scan, boolean needsOrder, LocalDate orderOn, String days, Late late, List<Added> added, List<String> early, String pay,
                       List<ControlGate.Point> points, boolean canWrite, boolean canValidate, String rev) {}

    public record LevelRequest(Integer from, BigDecimal rate) {}

    /** answer: VALUE, NOTHING, or null = not answered. */
    public record FactRequest(Kind kind, String answer, LocalDate day, BigDecimal number, BigDecimal share, List<String> choice, List<LevelRequest> levels, String page) {}

    public record Change(List<FactRequest> facts, String rev) {}

    public record ReadRequest(List<UUID> ids, String reason, String rev) {}

    public record Correction(FactRequest fact, String reason, String rev) {}

    public record AmendmentRequest(LocalDate signedOn, String object, List<FactRequest> facts, String rev) {}

    public record DaysRequest(LocalDate first, LocalDate last, String cause, String note) {}

    public record DecideRequest(boolean accept, String reason) {}

    private record Value(Kind kind, boolean nothing, LocalDate day, BigDecimal number, BigDecimal share, String choice, String levels, String page) {
        boolean same(Fact f) { return sameAnswer(f) && Objects.equals(page, f.page()); }
        boolean sameAnswer(Fact f) {
            return kind == f.kind() && nothing == f.nothing() && Objects.equals(day, f.day()) && equal(number, f.number()) && equal(share, f.share()) && Objects.equals(choice, f.choice())
                    && Objects.equals(levels, f.levels());
        }
        private static boolean equal(BigDecimal a, BigDecimal b) { return a == null ? b == null : b != null && a.compareTo(b) == 0; }
    }

    private static final int MOST_DAYS = 3650;
    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private final JdbcTemplate jdbc;
    private final SubcontractAccess access;
    private final ContractFacts facts;
    private final ContractDays days;
    private final AccountQuery accounts;
    private final AmendmentService amendments;
    private final SubDues dues;
    private final ControlGate gate;
    private final PaperFiling papers;
    private final EventLogService audit;

    public FactService(JdbcTemplate jdbc, SubcontractAccess access, ContractFacts facts, ContractDays days, AccountQuery accounts, AmendmentService amendments, SubDues dues, ControlGate gate,
                       PaperFiling papers, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.facts = facts;
        this.days = days;
        this.accounts = accounts;
        this.amendments = amendments;
        this.dues = dues;
        this.gate = gate;
        this.papers = papers;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Page page(AppUser me, UUID contractId) {
        Header h = access.header(me, contractId, SubcontractAccess.READ);
        LocalDate today = today();
        List<Fact> all = facts.all(me.getOrgId(), contractId);
        Map<Kind, Fact> now = ContractFacts.now(all, today), counting = ContractFacts.counting(all, today);
        boolean signed = signed(contractId);
        LocalDate order = days.order(contractId);
        List<Added> added = days.added(me.getOrgId(), contractId);
        ContractDays.State state = signed ? days.state(h, counting, order, added, today) : null;
        SubDues.Due due = signed ? dues.of(me).get(contractId) : null;
        Fact start = now.get(Kind.START);
        return new Page(java.util.Arrays.stream(Kind.values()).map(k -> line(k, all, now.get(k), today)).toList(), signed, scan(contractId), signed && start != null && start.chose("ORDER"), order,
                state == null ? null : state.sentence(), late(me, h, counting, state), added, signed ? early(me, h) : List.of(), due == null ? null : due.note(),
                signed ? List.of() : gate.points(me.getOrgId(), open(now)), access.may(me, h.projectId(), SubcontractAccess.WRITE), access.may(me, h.projectId(), SubcontractAccess.VALIDATE), rev(all));
    }

    private static Line line(Kind k, List<Fact> all, Fact now, LocalDate today) {
        List<Fact> mine = all.stream().filter(f -> f.kind() == k).toList();
        String coming = mine.stream().filter(f -> f.from() != null && f.from().isAfter(today)).findFirst()
                .map(f -> FactWords.said(f) + ", à partir du " + SubcontractWords.day(f.from()) + " (avenant n° " + f.amendment() + ")").orElse(null);
        List<String> before = new ArrayList<>();
        for (Fact f : mine) {
            if (f == now || f.from() != null && f.from().isAfter(today)) continue;
            Fact by = mine.stream().filter(x -> f.id().equals(x.corrects())).findFirst().orElse(null);
            before.addFirst(FactWords.said(f) + (by == null ? ", jusqu'à l'avenant" : ", corrigé par " + by.typedBy() + " : " + by.reason()));
        }
        return new Line(k, FactWords.label(k), k.money, now, now == null ? null : FactWords.said(now), now != null && now.waits(), coming, before);
    }

    /** CF7: what nobody answered, and what is not written. The signature asks the same (see {@link ContractProofService#sign}). */
    static List<Found> open(Map<Kind, Fact> now) {
        List<String> silent = java.util.Arrays.stream(Kind.values()).filter(k -> !now.containsKey(k)).map(k -> FactWords.label(k).toLowerCase(java.util.Locale.FRANCE)).toList();
        List<String> nothing = now.values().stream().filter(Fact::nothing).map(f -> FactWords.label(f.kind()).toLowerCase(java.util.Locale.FRANCE)).toList();
        if (silent.isEmpty() && nothing.isEmpty()) return List.of();
        String text = silent.size() == Kind.values().length ? "Personne n'a recopié ce que dit le contrat."
                : (silent.isEmpty() ? "" : "Pas encore répondu : " + String.join(", ", silent) + ".") + (nothing.isEmpty() ? "" : (silent.isEmpty() ? "" : " ") + "Rien n'est écrit sur : " + String.join(", ", nothing) + ".");
        return List.of(new Found(Control.SUB_FACTS_OPEN, null, text));
    }

    /** CF10. The cap that nobody read is not a cap: the amount would be too high, so nothing is proposed until it is read. */
    private Late late(AppUser me, Header h, Map<Kind, Fact> counting, ContractDays.State state) {
        Fact f = counting.get(Kind.LATE);
        if (state == null || state.clock() == null || f == null) return null;
        // what « Déductions » holds already: his days may have changed since (days added, a correction, an avenant)
        BigDecimal held = jdbc.query("select unit_price from sub_charge where contract_id = ? and source = 'LATE' and archived_at is null and decision in ('ASK', 'DEDUCT')", (rs, n) -> rs.getBigDecimal(1), h.id())
                .stream().findFirst().orElse(null);
        boolean proposed = Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from sub_charge where contract_id = ? and source = 'LATE' and archived_at is null)", Boolean.class, h.id()));
        if (state.clock().late() == 0) {
            return held == null || held.signum() == 0 ? null : new Late(null, "Il n'est plus en retard, mais " + SubcontractWords.tnd(held) + " sont dans « Déductions » : retirez cette ligne.", false, true);
        }
        Fact cap = counting.get(Kind.LATE_CAP);
        if (cap == null && facts.all(me.getOrgId(), h.id()).stream().anyMatch(x -> x.kind() == Kind.LATE_CAP && x.waits())) {
            return new Late(null, "Le plafond du retard n'est pas encore relu : le montant ne peut pas être proposé.", false, proposed);
        }
        ContractClock.Cost c = ContractClock.cost(f.choice(), f.number(), ContractClock.levels(f.levels()), cap == null ? null : cap.number(), state.clock().late(),
                accounts.account(me, h).contractAmount(), h.retentionRate());
        String differs = held == null || c.amount() != null && held.compareTo(c.amount()) == 0 ? ""
                : ". « Déductions » garde " + SubcontractWords.tnd(held) + " : retirez cette ligne pour la recalculer";
        return new Late(c.amount(), differs.isEmpty() ? c.words() : c.words().replaceFirst("\\.$", "") + differs, c.amount() != null && c.amount().signum() > 0 && !proposed, proposed);
    }

    private List<String> early(AppUser me, Header h) {
        if (h.signedOn() == null) return List.of();
        return jdbc.queryForObject("""
                select (select min(a.period_end) from sub_attachment a where a.contract_id = c.id and a.status = 'VALIDATED' and a.archived_at is null and a.period_end < c.signed_on),
                       (select min(m.movement_date) from cash_movement m where m.org_id = c.org_id and m.party_id = c.party_id and m.project_id = c.project_id and m.movement_type = 'OUT' and m.status = 'POSTED'
                           and m.reverses_id is null and m.movement_date < c.signed_on and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')),
                       (select min(s.move_date) from sub_handed g join stock_move s on s.id = g.move_id where g.party_id = c.party_id and s.org_id = c.org_id and s.project_id = c.project_id and s.move_date < c.signed_on)
                  from sub_contract c where c.id = ? and c.org_id = ?
                """, (rs, n) -> {
            List<String> out = new ArrayList<>();
            String[] what = {"Travail validé", "Paiement", "Matériel remis"};
            for (int i = 0; i < what.length; i++) if (rs.getDate(i + 1) != null) out.add(what[i] + " avant la signature : le " + SubcontractWords.day(rs.getDate(i + 1).toLocalDate()) + ".");
            return out;
        }, h.id(), me.getOrgId());
    }

    /** CF1, CF3, CF5. Before the signature everything may change; after it, only an answer that nobody gave. */
    @Transactional
    public void save(AppUser me, UUID contractId, Change r) {
        access.header(me, contractId, SubcontractAccess.WRITE);
        if (r == null || r.facts() == null) throw new BadRequestException("SUBCONTRACT_EMPTY", "Formulaire vide.");
        List<Fact> all = lock(me, contractId, r.rev());
        Map<Kind, Fact> now = ContractFacts.now(all, LocalDate.MAX);
        boolean signed = signed(contractId);
        for (FactRequest q : r.facts()) {
            Fact had = now.get(kind(q));
            Value v = q.answer() == null ? null : check(q);
            if (had == null ? v == null : v != null && v.same(had)) continue;
            if (signed && had != null) throw frozen();
            if (v == null) jdbc.update("delete from sub_contract_fact where id = ?", had.id());
            else if (had == null) insert(me, contractId, v, "FIRST", null, null, null, null);
            else jdbc.update("""
                    update sub_contract_fact set answer = ?, day = ?, number = ?, share = ?, choice = ?, levels = ?, page = ?, typed_by = ?, typed_at = now(), read_by = null, read_at = null where id = ?
                    """, v.nothing() ? "NOTHING" : "VALUE", date(v.day()), v.number(), v.share(), v.choice(), v.levels(), v.page(), me.getId(), had.id());
        }
        audit.log("SUBCONTRACT_FACTS_SAVED", "sub_contract", contractId, "{}");
    }

    /** CF4: a second person, beside the scan. */
    @Transactional
    public void read(AppUser me, UUID contractId, ReadRequest r) {
        Header h = access.header(me, contractId, SubcontractAccess.VALIDATE);
        if (r == null || r.ids() == null || r.ids().isEmpty()) throw new BadRequestException("SUBCONTRACT_EMPTY", "Choisissez ce que vous avez relu.");
        List<Fact> all = lock(me, contractId, r.rev());
        if (!scan(contractId)) throw new BusinessRuleException("SUBCONTRACT_FACT_NO_SCAN", "Ajoutez d'abord le contrat signé : on relit une réponse à côté du papier.");
        List<Fact> asked = r.ids().stream().distinct().map(id -> fact(all, id)).filter(Fact::waits).toList();
        List<String> mine = asked.stream().filter(f -> f.typedById().equals(me.getId())).map(f -> "« " + FactWords.label(f.kind()) + " »").toList();
        if (!mine.isEmpty()) {
            gate.pass(me, "sub_contract", contractId, h.projectId(), List.of(new Found(Control.SUB_FACT_SELF_READ, null, "Vous avez saisi et relu " + String.join(", ", mine) + " : une deuxième personne est plus sûre.")), r.reason());
        }
        for (Fact f : asked) jdbc.update("update sub_contract_fact set read_by = ?, read_at = now() where id = ?", me.getId(), f.id());
        audit.log("SUBCONTRACT_FACTS_READ", "sub_contract", contractId, "{\"facts\":" + asked.size() + "}");
    }

    /** CF5: the typing was wrong, the paper was right. The old answer stays visible, and counts until the new one is read. */
    @Transactional
    public void correct(AppUser me, UUID contractId, UUID factId, Correction r) {
        access.header(me, contractId, SubcontractAccess.VALIDATE);
        if (r == null || r.fact() == null || r.fact().answer() == null) throw new BadRequestException("SUBCONTRACT_EMPTY", "Dites ce que dit le papier.");
        List<Fact> all = lock(me, contractId, r.rev());
        if (!signed(contractId)) throw new BusinessRuleException("SUBCONTRACT_FACT_DRAFT", "Le contrat n'est pas signé : changez directement la réponse.");
        Fact f = fact(all, factId);
        if (all.stream().anyMatch(x -> f.id().equals(x.corrects()))) throw changed();
        Value v = check(r.fact());
        if (v.kind() != f.kind()) throw new BadRequestException("SUBCONTRACT_FACT_INVALID", "Cette correction ne parle pas de la même réponse.");
        if (v.same(f)) throw new BadRequestException("SUBCONTRACT_FACT_SAME", "C'est la même réponse : rien à corriger.");
        insert(me, contractId, v, "CORRECTION", f.id(), null, f.from(), reason(r.reason()));
        audit.log("SUBCONTRACT_FACT_CORRECTED", "sub_contract", contractId, "{\"kind\":\"" + f.kind() + "\"}");
    }

    /** CF6: the contract itself changed, from the day of its avenant. */
    @Transactional
    public UUID amend(AppUser me, UUID contractId, AmendmentRequest r) {
        Header h = access.header(me, contractId, SubcontractAccess.VALIDATE);
        if (r == null || r.facts() == null || r.facts().isEmpty()) throw new BadRequestException("SUBCONTRACT_AMENDMENT_EMPTY", "Un avenant change au moins une réponse.");
        List<Fact> all = lock(me, contractId, r.rev());
        if (!signed(contractId)) throw new BusinessRuleException("SUBCONTRACT_FACT_DRAFT", "Le contrat n'est pas signé : changez directement la réponse.");
        Map<Kind, Fact> now = ContractFacts.now(all, LocalDate.MAX);
        List<Value> values = r.facts().stream().map(FactService::check).filter(v -> now.get(v.kind()) == null || !v.same(now.get(v.kind()))).toList();
        if (values.stream().allMatch(v -> now.get(v.kind()) != null && v.sameAnswer(now.get(v.kind())))) throw new BadRequestException("SUBCONTRACT_AMENDMENT_EMPTY", "Un avenant change au moins une réponse.");
        if (values.stream().map(Value::kind).distinct().count() != values.size()) throw new BadRequestException("SUBCONTRACT_FACT_INVALID", "Une réponse est écrite deux fois.");
        UUID id = amendments.open(me, h, r.signedOn(), r.object());
        for (Value v : values) insert(me, contractId, v, "AMENDMENT", null, id, r.signedOn(), null);
        return id;
    }

    @Transactional
    public void amendmentPaper(Authentication auth, AppUser me, UUID contractId, UUID amendmentId, MultipartFile file) {
        Header h = access.header(me, contractId, SubcontractAccess.WRITE);
        Integer number = jdbc.queryForList("select number from sub_amendment where id = ? and contract_id = ?", Integer.class, amendmentId, contractId).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("SUB_AMENDMENT_NOT_FOUND", "Avenant introuvable."));
        UUID document = papers.file(auth, h.projectId(), "01_ADMIN.MARCHE", "Avenant " + number + " " + h.reference(), DocType.MARCHE, file);
        jdbc.update("update sub_amendment set document_id = ? where id = ?", document, amendmentId);
    }

    @Transactional
    public void order(AppUser me, UUID contractId, LocalDate day) {
        access.header(me, contractId, SubcontractAccess.WRITE);
        List<Fact> all = lock(me, contractId, null);
        Fact start = ContractFacts.now(all, today()).get(Kind.START);
        if (!signed(contractId) || start == null || !start.chose("ORDER")) throw new BusinessRuleException("SUBCONTRACT_NO_ORDER", "Ce contrat signé ne commence pas à un ordre de commencer.");
        if (day == null || day.isAfter(today()) || day.getYear() < 2000) throw new BadRequestException("SUBCONTRACT_DATE_INVALID", "Indiquez le jour de l'ordre de commencer, pas dans le futur.");
        jdbc.update("update sub_contract_check set start_order_on = ?, updated_by = ?, updated_at = now() where contract_id = ?", date(day), me.getId(), contractId);
        audit.log("SUBCONTRACT_START_ORDER", "sub_contract", contractId, "{\"day\":\"" + day + "\"}");
    }

    /** CF9: who validates the work adds the days at once; the others ask. */
    @Transactional
    public UUID addDays(AppUser me, UUID contractId, DaysRequest r) {
        Header h = access.header(me, contractId, SubcontractAccess.WRITE);
        if (r == null || r.first() == null || r.last() == null || r.last().isBefore(r.first()) || r.first().getYear() < 2000 || java.time.temporal.ChronoUnit.DAYS.between(r.first(), r.last()) > 365) {
            throw new BadRequestException("SUBCONTRACT_DAYS_INVALID", "Donnez le premier et le dernier jour, un an au plus.");
        }
        if (r.last().isAfter(today())) throw new BadRequestException("SUBCONTRACT_DAYS_FUTURE", "Ces jours ne sont pas encore passés : ajoutez-les quand ils sont finis.");
        if (r.cause() == null || !List.of("WEATHER", "OUR_LATE", "OTHER").contains(r.cause())) throw new BadRequestException("SUBCONTRACT_DAYS_CAUSE", "Dites pourquoi ces jours ne comptent pas.");
        lock(me, contractId, null);
        if (Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from sub_day_added where contract_id = ? and first_day = ? and last_day = ? and cause = ? and status <> 'REFUSED')",
                Boolean.class, contractId, date(r.first()), date(r.last()), r.cause()))) {
            throw new BusinessRuleException("SUBCONTRACT_DAYS_TWICE", "Ces jours sont déjà écrits, pour la même raison.");
        }
        boolean yes = access.may(me, h.projectId(), SubcontractAccess.VALIDATE);
        UUID id = jdbc.queryForObject("""
                insert into sub_day_added (org_id, contract_id, first_day, last_day, cause, note, status, decided_by, decided_at, created_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, case when ? then now() end, ?) returning id
                """, UUID.class, me.getOrgId(), contractId, date(r.first()), date(r.last()), r.cause(), reason(r.note()), yes ? "ACCEPTED" : "ASKED", yes ? me.getId() : null, yes, me.getId());
        audit.log("SUBCONTRACT_DAYS_ASKED", "sub_contract", contractId, "{\"accepted\":" + yes + "}");
        return id;
    }

    /** A decision may change, with its reason; the history keeps both. */
    @Transactional
    public void decideDays(AppUser me, UUID contractId, UUID id, DecideRequest r) {
        access.header(me, contractId, SubcontractAccess.VALIDATE);
        if (r == null) throw new BadRequestException("SUBCONTRACT_EMPTY", "Formulaire vide.");
        String had = jdbc.queryForList("select status from sub_day_added where id = ? and contract_id = ? for update", String.class, id, contractId).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("SUB_DAYS_NOT_FOUND", "Jours introuvables."));
        String next = r.accept() ? "ACCEPTED" : "REFUSED";
        if (had.equals(next)) return;
        String why = r.accept() && "ASKED".equals(had) && (r.reason() == null || r.reason().isBlank()) ? null : reason(r.reason());
        jdbc.update("update sub_day_added set status = ?, decision = ?, decided_by = ?, decided_at = now() where id = ?", next, why, me.getId(), id);
        audit.log("SUBCONTRACT_DAYS_DECIDED", "sub_contract", contractId, "{\"status\":\"" + next + "\"}");
    }

    /** CF10: into « Déductions », « À décider ». Nothing is deducted here. */
    @Transactional
    public void proposeLate(AppUser me, UUID contractId) {
        Header h = access.header(me, contractId, SubcontractAccess.VALIDATE);
        List<Fact> all = lock(me, contractId, null);
        Map<Kind, Fact> counting = ContractFacts.counting(all, today());
        ContractDays.State state = signed(contractId) ? days.state(h, counting, days.order(contractId), days.added(me.getOrgId(), contractId), today()) : null;
        Late late = late(me, h, counting, state);
        if (late != null && late.proposed()) throw new BusinessRuleException("SUBCONTRACT_LATE_TWICE", "Ce retard est déjà dans « Déductions ». Retirez-le d'abord pour le recalculer.");
        if (late == null || !late.open()) throw new BusinessRuleException("SUBCONTRACT_LATE_NONE", late == null ? "Il n'est pas en retard, ou son contrat ne dit rien du retard." : late.words());
        jdbc.update("""
                insert into sub_charge (org_id, contract_id, source, unit_price, decision, created_by, lent_ref, lent_day, lent_name, lent_author) values (?, ?, 'LATE', ?, 'ASK', ?, ?, ?, ?, ?)
                """, me.getOrgId(), contractId, late.amount(), me.getId(), contractId, date(today()), late.words(), me.getId());
        audit.log("SUBCONTRACT_LATE_PROPOSED", "sub_contract", contractId, "{}");
    }

    // ---- the answers

    private static Kind kind(FactRequest q) {
        if (q == null || q.kind() == null) throw new BadRequestException("SUBCONTRACT_FACT_INVALID", "Réponse inconnue : rechargez la page.");
        return q.kind();
    }

    private static Value check(FactRequest q) {
        Kind k = kind(q);
        String page = q.page() == null || q.page().isBlank() ? null : q.page().trim();
        if (page != null && page.length() > 20) throw bad(k, "la page a 20 caractères au plus.");
        if ("NOTHING".equals(q.answer())) return new Value(k, true, null, null, null, null, null, page);
        if (!"VALUE".equals(q.answer())) throw bad(k, "dites une valeur, ou « rien n'est écrit ».");
        String choice = choice(k, q.choice());
        LocalDate day = null;
        BigDecimal number = null, share = null;
        String levels = null;
        switch (k) {
            case START -> {
                if ("DAY".equals(choice) && ((day = q.day()) == null || day.getYear() < 2000 || day.getYear() > 2100)) throw bad(k, "indiquez le jour.");
            }
            case DAYS -> number = days(k, q.number(), 1);
            case NOTICE -> number = days(k, q.number(), 1);
            case PAY -> {
                number = days(k, q.number(), 0);
                if ("CLIENT".equals(choice) && q.share() != null && q.share().compareTo(HUNDRED) != 0) share = percent(k, q.share());
            }
            case LATE -> {
                if ("LEVELS".equals(choice)) levels = levels(k, q.levels());
                else if ((number = q.number()) == null || number.signum() <= 0 || number.stripTrailingZeros().scale() > 3 || number.compareTo(new BigDecimal("DAY_RATE".equals(choice) ? "1000" : "1000000")) > 0) {
                    throw bad(k, "DAY_RATE".equals(choice) ? "écrivez la part par jour, par exemple 1 ‰." : "écrivez le montant par jour, trois décimales au plus.");
                }
            }
            case LATE_CAP, LOSSES -> number = percent(k, q.number());
            default -> { }
        }
        return new Value(k, false, day, number, share, choice, levels, page);
    }

    private static String choice(Kind k, List<String> asked) {
        if (k.choices.isEmpty()) return null;
        List<String> known = k.choices.keySet().stream().filter(c -> asked != null && asked.contains(c)).toList();     // always in the same order
        if (known.isEmpty() || known.size() != asked.stream().distinct().count() || !k.many && known.size() > 1) throw bad(k, k.many ? "choisissez au moins une réponse." : "choisissez une réponse.");
        return String.join(",", known);
    }

    private static BigDecimal days(Kind k, BigDecimal n, int least) {
        if (n == null || n.stripTrailingZeros().scale() > 0 || n.compareTo(BigDecimal.valueOf(least)) < 0 || n.compareTo(BigDecimal.valueOf(MOST_DAYS)) > 0) throw bad(k, "écrivez un nombre de jours, de " + least + " à " + MOST_DAYS + ".");
        return n;
    }

    private static BigDecimal percent(Kind k, BigDecimal n) {
        if (n == null || n.signum() <= 0 || n.compareTo(HUNDRED) > 0 || n.stripTrailingZeros().scale() > 2) throw bad(k, "écrivez un pourcentage, de 0,01 à 100.");
        return n;
    }

    private static String levels(Kind k, List<LevelRequest> asked) {
        if (asked == null || asked.isEmpty() || asked.size() > ContractClock.MOST_LEVELS) throw bad(k, "écrivez de 1 à " + ContractClock.MOST_LEVELS + " paliers.");
        List<ContractClock.Level> out = new ArrayList<>();
        for (LevelRequest l : asked) {
            if (l.from() == null || l.from() < 1 || l.from() > 999 || !out.isEmpty() && l.from() <= out.getLast().from()) throw bad(k, "chaque palier commence après le précédent (en jours).");
            out.add(new ContractClock.Level(l.from(), percent(k, l.rate())));
        }
        return ContractClock.write(out);
    }

    // ---- the row

    private void insert(AppUser me, UUID contractId, Value v, String source, UUID corrects, UUID amendment, LocalDate from, String reason) {
        jdbc.update("""
                insert into sub_contract_fact (org_id, contract_id, kind, answer, day, number, share, choice, levels, page, source, corrects_id, amendment_id, from_on, reason, typed_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, me.getOrgId(), contractId, v.kind().name(), v.nothing() ? "NOTHING" : "VALUE", date(v.day()), v.number(), v.share(), v.choice(), v.levels(), v.page(), source, corrects, amendment,
                date(from), reason, me.getId());
    }

    /** The same row as the signature (sub_contract_check): never a fact changed while somebody signs. rev null: not compared. */
    private List<Fact> lock(AppUser me, UUID contractId, String rev) {
        jdbc.update("insert into sub_contract_check (contract_id, org_id, updated_by) values (?, ?, ?) on conflict do nothing", contractId, me.getOrgId(), me.getId());
        jdbc.queryForObject("select version from sub_contract_check where contract_id = ? for update", Integer.class, contractId);
        List<Fact> all = facts.all(me.getOrgId(), contractId);
        if (rev != null && !rev.equals(rev(all))) throw changed();
        return all;
    }

    private static String rev(List<Fact> all) {
        return Integer.toHexString(all.stream().map(f -> f.id() + "|" + f.typedAt().toInstant() + "|" + (f.readAt() != null)).sorted().toList().hashCode());
    }

    private static Fact fact(List<Fact> all, UUID id) {
        return all.stream().filter(f -> f.id().equals(id)).findFirst().orElseThrow(() -> new ResourceNotFoundException("SUBCONTRACT_FACT_NOT_FOUND", "Réponse introuvable : rechargez la page."));
    }

    private boolean signed(UUID contractId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from sub_contract_check where contract_id = ? and signed_at is not null)", Boolean.class, contractId));
    }

    private boolean scan(UUID contractId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from sub_contract_check where contract_id = ? and contract_document_id is not null)", Boolean.class, contractId));
    }

    private static String reason(String text) {
        String why = text == null ? "" : text.trim();
        if (why.length() < 3 || why.length() > 300) throw new BadRequestException("REASON_REQUIRED", "Dites pourquoi (3 à 300 caractères).");
        return why;
    }

    private static LocalDate today() { return LocalDate.now(SubcontractAccess.TUNIS); }
    private static Date date(LocalDate d) { return d == null ? null : Date.valueOf(d); }
    private static BadRequestException bad(Kind k, String text) { return new BadRequestException("SUBCONTRACT_FACT_INVALID", "« " + FactWords.label(k) + " » : " + text); }
    private static BusinessRuleException changed() { return new BusinessRuleException("SUBCONTRACT_FACT_CHANGED", "Une autre personne vient de changer ces réponses. Rechargez la page, puis recommencez."); }
    private static BusinessRuleException frozen() {
        return new BusinessRuleException("SUBCONTRACT_FACT_FROZEN", "Ce contrat est signé : corrigez d'après le papier, avec un motif, ou enregistrez un avenant.");
    }
}
