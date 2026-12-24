package tn.hydra.market.claim;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.market.MarketAccess;
import tn.hydra.market.MarketAccess.Header;
import tn.hydra.market.MarketBills;
import tn.hydra.market.claim.ClaimRules.Kind;
import tn.hydra.market.claim.ClaimRules.State;
import tn.hydra.market.extra.ExtraClaims;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** R-54-12 (AR6): a person decides to ask or not, says when the client received the request, and what he answered. It writes no money. */
@Service
public class ClaimService {

    /** id: chosen by the screen, so a claim sent twice is one claim (BE-08). dropReason: the company does not ask; the amount is then what it gives up. */
    public record ClaimRequest(UUID id, UUID marketId, String kind, UUID stopId, BigDecimal amount, String note, String dropReason, Integer version) {}

    public record AskedRequest(LocalDate on, String ref, Integer version) {}

    /** amount null: refused. */
    public record AnswerRequest(LocalDate on, BigDecimal amount, String note, Integer version) {}

    public record WhyRequest(String reason, Integer version) {}

    private static final BigDecimal BIG = new BigDecimal("1000000000000");

    private final JdbcTemplate jdbc;
    private final MarketAccess access;
    private final MarketBills bills;
    private final ClaimQuery query;
    private final ExtraClaims extras;
    private final EventLogService audit;

    public ClaimService(JdbcTemplate jdbc, MarketAccess access, MarketBills bills, ClaimQuery query, ExtraClaims extras, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.bills = bills;
        this.query = query;
        this.extras = extras;
        this.audit = audit;
    }

    @Transactional
    public UUID create(AppUser me, ClaimRequest r) {
        if (r == null || r.id() == null || r.marketId() == null) throw new BadRequestException("CLAIM_EMPTY", "Choisissez le marché.");
        Header h = access.header(me, r.marketId(), MarketAccess.READ);
        if (!bills.may(me, h, MarketAccess.WRITE)) throw new AccessDeniedException("Claim: " + h.id());
        jdbc.queryForList("select id from mkt_market where id = ? and org_id = ? for no key update", UUID.class, h.id(), me.getOrgId());
        if (!jdbc.queryForList("select 1 from mkt_claim where id = ? and org_id = ?", r.id(), me.getOrgId()).isEmpty()) return r.id();
        Kind kind = kind(r.kind());
        String dropped = r.dropReason() == null ? null : need(r.dropReason());
        if (dropped == null || r.amount() != null) money(r.amount(), "Le montant demandé");
        if (r.stopId() != null && (kind != Kind.INDEMNITY || jdbc.queryForList("select 1 from mkt_stop where id = ? and org_id = ? and project_id = ? and cancelled_at is null", r.stopId(), me.getOrgId(), h.projectId()).isEmpty())) {
            throw new BadRequestException("CLAIM_STOP", "Cet arrêt n'est pas sur ce chantier.");
        }
        ClaimQuery.Row seen = query.proposed(me, h.id(), kind);
        ExtraClaims.Found extra = kind == Kind.EXTRA_WORK ? extras.found(me.getOrgId(), h.projectId()) : null;
        if (kind == Kind.EXTRA_WORK && (extra == null || extra.priced() == 0)) throw new BusinessRuleException("CLAIM_NO_EXTRA", "Aucun travail en plus avec un prix n'attend sur ce chantier. Notez d'abord le travail dans « Travaux en plus ».");
        String detail = extra != null ? extra.detail() : kind == Kind.LATE_INTEREST && dropped == null && seen != null && seen.missing() == null ? query.detail(me, seen) : null;
        try {
            jdbc.update("insert into mkt_claim (id, org_id, market_id, kind, stop_id, amount, note, drop_reason, reason, detail, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    r.id(), me.getOrgId(), h.id(), kind.name(), r.stopId(), r.amount(), text(r.note(), 1000, "La note"), dropped, r.stopId() != null || seen == null ? null : seen.reason(), detail, me.getId());
        } catch (DuplicateKeyException e) {
            throw new BusinessRuleException("CLAIM_EXISTS", "Une autre personne l'a déjà fait : rechargez la page.");
        }
        if (extra != null) extras.asked(me.getOrgId(), r.id(), extra.ids());
        audit.log(dropped == null ? "CLAIM_CREATED" : "CLAIM_DROPPED", "mkt_claim", r.id(), "{\"kind\":\"" + kind + "\"}");
        return r.id();
    }

    /** The amount and the note, before the request leaves. */
    @Transactional
    public void change(AppUser me, UUID id, ClaimRequest r) {
        follow(me, id, State.TO_ASK);
        money(r.amount(), "Le montant demandé");
        saved(jdbc.update("update mkt_claim set amount = ?, note = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and version = ?",
                r.amount(), text(r.note(), 1000, "La note"), me.getId(), id, me.getOrgId(), r.version()));
        audit.log("CLAIM_CHANGED", "mkt_claim", id, "{}");
    }

    @Transactional
    public void asked(AppUser me, UUID id, AskedRequest r) {
        follow(me, id, State.TO_ASK);
        saved(jdbc.update("update mkt_claim set asked_on = ?, ask_ref = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and version = ?",
                day(r.on(), "la demande"), text(r.ref(), 60, "Le numéro de la lettre"), me.getId(), id, me.getOrgId(), r.version()));
        audit.log("CLAIM_ASKED", "mkt_claim", id, "{\"on\":\"" + r.on() + "\"}");
    }

    /** LR8: the stamped letter says it. The right on the claim was checked when the letter was linked. */
    @Transactional
    public void askedByLetter(AppUser me, UUID id, LocalDate on, String number) {
        jdbc.update("update mkt_claim set asked_on = ?, ask_ref = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and asked_on is null and drop_reason is null and cancelled_at is null",
                on, number, me.getId(), id, me.getOrgId());
    }

    /** LR8: that letter is cancelled: the claim is to ask again, unless the client has already answered. */
    @Transactional
    public void letterCancelled(AppUser me, UUID id, String number) {
        if (jdbc.update("update mkt_claim set asked_on = null, ask_ref = null, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and ask_ref = ? and answered_on is null and cancelled_at is null",
                me.getId(), id, me.getOrgId(), number) > 0) audit.log("CLAIM_STEP_CANCELLED", "mkt_claim", id, "{}");
    }

    @Transactional
    public void answer(AppUser me, UUID id, AnswerRequest r) {
        ClaimQuery.Row c = follow(me, id, State.WAITING);
        if (day(r.on(), "la réponse").isBefore(c.askedOn())) throw new BadRequestException("CLAIM_ANSWER_BEFORE", "La demande est du " + ClaimWords.day(c.askedOn()) + " : la réponse vient après.");
        if (r.amount() != null) money(r.amount(), "Le montant accepté");
        saved(jdbc.update("update mkt_claim set answered_on = ?, accepted_amount = ?, answer_note = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and version = ?",
                r.on(), r.amount(), text(r.note(), 500, "La réponse"), me.getId(), id, me.getOrgId(), r.version()));
        audit.log(r.amount() == null ? "CLAIM_REFUSED" : "CLAIM_ACCEPTED", "mkt_claim", id, "{}");
    }

    /** The last step was said by mistake: the answer, then the request. */
    @Transactional
    public void undo(AppUser me, UUID id, Integer version) {
        ClaimQuery.Row c = follow(me, id, null);
        if (c.askedOn() == null) throw new BusinessRuleException("CLAIM_NOTHING_TO_UNDO", "Il n'y a pas d'étape à annuler.");
        saved(jdbc.update(c.answeredOn() != null
                        ? "update mkt_claim set answered_on = null, accepted_amount = null, answer_note = null, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and version = ?"
                        : "update mkt_claim set asked_on = null, ask_ref = null, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and version = ?",
                me.getId(), id, me.getOrgId(), version));
        audit.log("CLAIM_STEP_CANCELLED", "mkt_claim", id, "{}");
    }

    /** A claim made by mistake, or a refusal to ask that changes: HYDRA proposes it again. */
    @Transactional
    public void cancel(AppUser me, UUID id, WhyRequest r) {
        follow(me, id, null);
        saved(jdbc.update("update mkt_claim set cancelled_at = now(), cancelled_by = ?, cancel_reason = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ? and version = ? and cancelled_at is null",
                me.getId(), need(r.reason()), me.getId(), id, me.getOrgId(), r.version()));
        extras.takenBack(me.getOrgId(), id);
        audit.log("CLAIM_CANCELLED", "mkt_claim", id, "{}");
    }

    private ClaimQuery.Row follow(AppUser me, UUID id, State needed) {
        jdbc.queryForList("select id from mkt_claim where id = ? and org_id = ? for no key update", UUID.class, id, me.getOrgId());
        ClaimQuery.Row c = query.one(me, id);
        if (!c.canWrite()) throw new AccessDeniedException("Claim: " + id);
        if (needed != null && c.state() != needed) throw new BusinessRuleException("CLAIM_STATE", "Cette réclamation est « " + ClaimWords.state(c.state()) + " » : cette étape n'est pas possible maintenant.");
        return c;
    }

    private static Kind kind(String s) {
        try {
            return Kind.valueOf(String.valueOf(s));
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("CLAIM_KIND", "Choisissez ce que vous réclamez.");
        }
    }

    static void money(BigDecimal v, String name) {
        if (v == null || v.signum() <= 0 || v.compareTo(BIG) > 0 || v.stripTrailingZeros().scale() > 3) throw new BadRequestException("CLAIM_AMOUNT", name + " : un montant plus grand que zéro, 3 décimales au plus.");
    }

    private static LocalDate day(LocalDate d, String what) {
        LocalDate today = LocalDate.now(MarketAccess.TUNIS);
        if (d == null) throw new BadRequestException("DATE_REQUIRED", "Indiquez la date : " + what + ".");
        if (d.isAfter(today)) throw new BadRequestException("DATE_FUTURE", "La date est dans le futur : " + what + ".");
        if (d.isBefore(today.minusYears(10))) throw new BadRequestException("DATE_FAR", "Vérifiez l'année : " + what + ".");
        return d;
    }

    private static String need(String s) {
        String t = text(s, 300, "La raison");
        if (t == null || t.length() < 3) throw new BadRequestException("REASON_REQUIRED", "Dites pourquoi, en quelques mots.");
        return t;
    }

    private static String text(String s, int max, String name) {
        if (s == null || s.isBlank()) return null;
        if (s.trim().length() > max) throw new BadRequestException("TEXT_TOO_LONG", name + " : " + max + " caractères au plus.");
        return s.trim();
    }

    private static void saved(int rows) {
        if (rows == 0) throw new BusinessRuleException("CLAIM_OLD_VERSION", "Une autre personne vient de changer cette réclamation. Rechargez la page, puis recommencez.");
    }

    /** Known to the letters: a claim this person may ask, on this chantier. */
    @Transactional(readOnly = true)
    public ClaimQuery.Row forLetter(AppUser me, UUID id) {
        ClaimQuery.Row c = query.one(me, id);
        if (!c.canWrite()) throw new AccessDeniedException("Claim: " + id);
        if (List.of(State.DROPPED, State.ACCEPTED).contains(c.state())) throw new BusinessRuleException("CLAIM_STATE", "Cette réclamation est « " + ClaimWords.state(c.state()) + " » : elle ne demande plus de lettre.");
        return c;
    }
}
