package tn.hydra.cash.rib;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.RibKey;
import tn.hydra.exception.BadRequestException;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.guard.ControlRules;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * T461 (docs/modules/cash/compte-bancaire.md): is the account of a transfer sure? Somebody else than the one who typed it validated it, and it did not change some days ago. If not, the company
 * chose what happens ({@link Control#PAY_ACCOUNT}); « Deuxième personne » stops the money at the last moment, whoever approved before. Cash and cheques are never concerned.
 */
@Component
public class AccountCheck {

    public static final String TRANSFER = "VIREMENT";
    private static final Map<String, String> HOW = Map.of("PHONE", "Appelé à son numéro habituel", "DOCUMENT", "Attestation de RIB de la banque vue", "IN_PERSON", "Confirmé par le tiers en personne");

    /** One account as HYDRA keeps it. by: who typed it. */
    record Account(UUID id, String rib, String bank, UUID by, Instant since) {}

    /** kind: NONE no validated account, WAITING a new one waits, OWN typed and validated by one person without a word, CHANGED some days ago. now: where the money goes. other: the old one, or the new one that waits. */
    record Doubt(String kind, Account now, Account other, boolean otherIsNew, String text) {}

    private final JdbcTemplate jdbc;
    private final ControlRules rules;
    private final ControlGate gate;
    private final EventLogService audit;

    AccountCheck(JdbcTemplate jdbc, ControlRules rules, ControlGate gate, EventLogService audit) {
        this.jdbc = jdbc;
        this.rules = rules;
        this.gate = gate;
        this.audit = audit;
    }

    /** CB-1, CB-3: said in the form before the sending. */
    public Optional<Found> found(UUID org, UUID party, String paymentMode, BigDecimal amount) {
        if (!TRANSFER.equals(paymentMode)) return Optional.empty();
        return doubt(party, rules.limit(org, Control.PAY_ACCOUNT)).map(d -> new Found(Control.PAY_ACCOUNT, amount, d.text()));
    }

    /** CB-4: « Deuxième personne » asks nothing of who sends: the other person answers, on the page of the payment. */
    public boolean waitsForSecond(UUID org, List<Found> found) {
        return ControlGate.second(gate.points(org, found.stream().filter(f -> f.control() == Control.PAY_ACCOUNT).toList()));
    }

    /** CB-5: the reason written with the request is the answer about the account of this moment, not about one typed after. */
    @Transactional
    public void reasonAtSending(AppUser me, UUID movement, UUID party, String reason) {
        doubt(party, rules.limit(me.getOrgId(), Control.PAY_ACCOUNT)).ifPresent(d -> write(me, movement, d, null, reason.trim(), false));
    }

    /**
     * CB-6: the last moment before the money leaves, whatever the way. The account is read again: a RIB changed between the request and the yes is the fraud itself.
     * words: what this person wrote with the last yes, or null.
     */
    @Transactional
    public void beforePosting(AppUser by, UUID movement, String words) {
        Map<String, Object> m = jdbc.queryForMap("select party_id, project_id, amount, movement_type, payment_mode from cash_movement where id = ? and org_id = ?", movement, by.getOrgId());
        UUID party = (UUID) m.get("party_id");
        if (party == null || !"OUT".equals(m.get("movement_type")) || !TRANSFER.equals(m.get("payment_mode"))) return;
        ControlRules.Rule rule = rules.of(by.getOrgId()).get(Control.PAY_ACCOUNT);
        if (rule.mode() == Control.Mode.OFF || rule.mode() == Control.Mode.WARN || ((BigDecimal) m.get("amount")).compareTo(rule.fromAmount()) < 0) return;
        Doubt d = doubt(party, rule.limit()).orElse(null);
        if (d == null || d.now() == null && requiresRib(by.getOrgId()) || seen(movement, d)) return;      // no RIB where the company asks one: the database refuses by itself (T20)
        if (rule.mode() == Control.Mode.SECOND) {
            throw new BusinessRuleException("ACCOUNT_TO_CHECK", d.text() + " Le virement attend : une autre personne vérifie d'abord ce compte, sur la page de ce paiement. Le gérant peut passer seul, avec une raison.");
        }
        gate.pass(by, "cash_movement", movement, (UUID) m.get("project_id"), List.of(new Found(Control.PAY_ACCOUNT, (BigDecimal) m.get("amount"), d.text())), words);
        write(by, movement, d, null, words.trim(), false);
    }

    /** CB-4: another person says how the account was checked; the gérant alone writes why. */
    @Transactional
    public void answer(AppUser me, UUID movement, String how, String reason) {
        Map<String, Object> m = jdbc.queryForMap("select party_id, project_id, amount, created_by, status, movement_type, payment_mode from cash_movement where id = ? and org_id = ? for update", movement, me.getOrgId());
        Doubt d = !"DRAFT".equals(m.get("status")) || !"OUT".equals(m.get("movement_type")) || !TRANSFER.equals(m.get("payment_mode")) ? null
                : doubt((UUID) m.get("party_id"), rules.limit(me.getOrgId(), Control.PAY_ACCOUNT)).orElse(null);
        if (d == null || seen(movement, d)) throw new BusinessRuleException("ACCOUNT_NOTHING", "Il n'y a plus rien à vérifier sur ce compte. Rechargez la page.");
        boolean alone = alone(me, (UUID) m.get("created_by"), d);
        if (alone && !owner(me)) throw new AccessDeniedException("Une autre personne vérifie ce compte : vous avez demandé ce paiement, ou tapé ce RIB.");
        String code = how == null || how.isBlank() ? null : how.trim().toUpperCase(Locale.ROOT);
        String why = reason == null || reason.isBlank() ? null : reason.trim();
        if (code != null && !HOW.containsKey(code)) throw new BadRequestException("CHECK_REQUIRED", "Dites comment vous avez vérifié ce compte.");
        if (alone && (why == null || why.length() < 3)) throw new BadRequestException("ACCOUNT_REASON", "Vous passez seul : écrivez pourquoi. C'est gardé dans l'historique.");
        if (!alone && code == null) throw new BadRequestException("CHECK_REQUIRED", "Dites comment vous avez vérifié ce compte.");
        if (why != null && why.length() > 400) throw new BadRequestException("CONTROL_REASON_TOO_LONG", "Le motif a 400 caractères au plus.");
        String words = code == null ? why : why == null ? HOW.get(code) : HOW.get(code) + " : " + why;
        gate.pass(me, "cash_movement", movement, (UUID) m.get("project_id"), List.of(new Found(Control.PAY_ACCOUNT, (BigDecimal) m.get("amount"), d.text())), words);
        write(me, movement, d, code, why, alone);
        audit.log("PAYMENT_ACCOUNT_CHECKED", "cash_movement", movement, "{\"doubt\":\"" + d.kind() + "\",\"checked\":\"" + (code == null ? "" : code) + "\",\"alone\":" + alone + "}");
    }

    /** I asked this payment, or I typed one of the two accounts: I am not the second person. */
    boolean alone(AppUser me, UUID askedBy, Doubt d) {
        return me.getId().equals(askedBy) || d.now() != null && me.getId().equals(d.now().by()) || d.otherIsNew() && me.getId().equals(d.other().by());
    }

    /** CB-2. What is asked is decided in SQL once (hydra_account_doubt, V259), for every page. */
    Optional<Doubt> doubt(UUID party, BigDecimal days) {
        if (party == null) return Optional.empty();
        String kind = jdbc.queryForObject("select hydra_account_doubt(?, ?)", String.class, party, days);
        if (kind == null) return Optional.empty();
        Account now = account(party, "ACTIVE");
        Account other = "WAITING".equals(kind) ? account(party, "PROPOSED") : account(party, "REPLACED");
        return Optional.of(new Doubt(kind, now, other, "WAITING".equals(kind), switch (kind) {
            case "NONE" -> "Personne n'a validé le RIB de ce tiers dans HYDRA.";
            case "WAITING" -> "Un nouveau RIB de ce tiers, " + RibKey.masked(other.rib()) + ", n'est pas encore validé" + (now == null ? "." : " : HYDRA vire vers l'ancien, " + RibKey.masked(now.rib()) + ".");
            case "OWN" -> "Le RIB " + RibKey.masked(now.rib()) + " a été tapé et validé par la même personne, sans dire pourquoi.";
            default -> "Le RIB de ce tiers a changé " + ago(now.since()) + " : avant " + RibKey.masked(other.rib()) + ", maintenant " + RibKey.masked(now.rib()) + ".";
        }));
    }

    private Account account(UUID party, String status) {
        return jdbc.query("select id, rib, bank_name, proposed_by, coalesce(decided_at, proposed_at) from party_rib where party_id = ? and status = ? order by coalesce(replaced_at, decided_at, proposed_at) desc limit 1", (rs, i) ->
                new Account(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getObject(4, UUID.class), rs.getTimestamp(5).toInstant()), party, status).stream().findFirst().orElse(null);
    }

    /** What was looked at is this account, and no other. */
    private boolean seen(UUID movement, Doubt d) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select exists (select 1 from payment_account_check where movement_id = ? and rib_id is not distinct from ?::uuid and waiting_rib_id is not distinct from ?::uuid)
                """, Boolean.class, movement, id(d.now()), waiting(d)));
    }

    private void write(AppUser me, UUID movement, Doubt d, String how, String reason, boolean alone) {
        jdbc.update("insert into payment_account_check (org_id, movement_id, doubt, rib_id, waiting_rib_id, checked_how, reason, alone, checked_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                me.getOrgId(), movement, d.kind(), id(d.now()), waiting(d), how, reason, alone, me.getId());
    }

    private boolean requiresRib(UUID org) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from company_profile where org_id = ? and require_rib)", Boolean.class, org));
    }

    /** What the page of the payment shows. state: ASK somebody must look, SEEN somebody did, null nothing is asked. */
    public record Look(String state, String text, String nowRib, String nowBank, String otherRib, String otherBank, boolean otherIsNew, boolean mayAnswer, boolean alone, String by, Instant at, String how, String reason) {}

    /** full: this person reads whole numbers; the others read the end only. */
    Look look(AppUser me, UUID movement, UUID party, UUID askedBy, boolean draft, boolean full, boolean mayCheck) {
        record Seen(UUID rib, UUID waiting, String by, Timestamp at, String how, String reason) {}
        Seen seen = jdbc.query("""
                select k.rib_id, k.waiting_rib_id, coalesce(u.full_name, u.email), k.checked_at, k.checked_how, k.reason from payment_account_check k join app_user u on u.id = k.checked_by
                 where k.movement_id = ? order by k.checked_at desc limit 1
                """, (rs, i) -> new Seen(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getTimestamp(4), rs.getString(5), rs.getString(6)), movement).stream().findFirst().orElse(null);
        ControlRules.Rule rule = rules.of(me.getOrgId()).get(Control.PAY_ACCOUNT);
        Doubt d = draft && rule.mode() != Control.Mode.OFF ? doubt(party, rule.limit()).orElse(null) : null;
        boolean done = seen != null && (d == null || seen(movement, d));
        if (d == null && !done) return null;
        boolean asks = !done && rule.mode() == Control.Mode.SECOND;
        boolean alone = d != null && alone(me, askedBy, d);
        return new Look(done ? "SEEN" : asks ? "ASK" : null, d == null ? null : d.text(), d == null ? null : number(d.now(), full), d == null ? null : bank(d.now()), d == null ? null : number(d.other(), full),
                d == null ? null : bank(d.other()), d != null && d.otherIsNew(), asks && mayCheck && (!alone || owner(me)), alone, done ? seen.by() : null, done ? seen.at().toInstant() : null,
                done && seen.how() != null ? HOW.get(seen.how()) : null, done ? seen.reason() : null);
    }

    private static String number(Account a, boolean full) { return a == null ? null : full ? a.rib() : RibKey.masked(a.rib()); }

    private static String bank(Account a) { return a == null ? null : a.bank(); }

    private static UUID id(Account a) { return a == null ? null : a.id(); }

    private static UUID waiting(Doubt d) { return d.otherIsNew() ? id(d.other()) : null; }

    private static boolean owner(AppUser me) { return Boolean.TRUE.equals(me.getIsOwner()); }

    private static String ago(Instant at) {
        long days = Duration.between(at, Instant.now()).toDays();
        return days <= 0 ? "aujourd'hui" : days == 1 ? "hier" : "il y a " + days + " jours";
    }
}
