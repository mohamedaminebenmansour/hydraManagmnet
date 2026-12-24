package tn.hydra.cash.request;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.answer.AnswerVoice;
import tn.hydra.answer.Refusal;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.CashService;
import tn.hydra.cash.CashService.CreateMovementRequest;
import tn.hydra.exception.BadRequestException;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

/**
 * T130 (docs/modules/cash/demande-argent.md DA1 to DA6): the holder of a box asks for money, another person answers. The answer is a
 * transfer like any other: second person above the limit, balance, box to count, and the holder says « reçu ».
 */
@Service
public class MoneyRequestService {

    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    private static final BigDecimal MOST = new BigDecimal("1000000");

    /** phoneId, capturedAt and projectId: null from the office page. */
    public record Ask(UUID id, UUID boxId, BigDecimal amount, String reason, UUID projectId, UUID phoneId, Instant capturedAt) {}

    /** amount null = the amount asked. */
    public record Answer(UUID fromPotId, BigDecimal amount) {}

    private record Waiting(UUID potId, String potName, BigDecimal amount, String reason, UUID askedBy, String status) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final CashService cash;
    private final EventLogService audit;
    private final AnswerVoice voices;

    public MoneyRequestService(JdbcTemplate jdbc, AppUserRepository users, CashService cash, EventLogService audit, AnswerVoice voices) {
        this.voices = voices;
        this.jdbc = jdbc;
        this.users = users;
        this.cash = cash;
        this.audit = audit;
    }

    /** False: this person sent it before (DA2). */
    @Transactional
    public boolean ask(Authentication auth, Ask a) {
        AppUser me = me(auth);
        if (a.id() == null) throw new BadRequestException("ENTRY_ID_REQUIRED", "La demande n'a pas d'identifiant.");
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "money_request:" + a.boxId());
        List<UUID> before = jdbc.queryForList("select asked_by from money_request where id = ?", UUID.class, a.id());
        if (!before.isEmpty()) {
            if (!before.getFirst().equals(me.getId())) throw new BusinessRuleException("ENTRY_ID_USED", "Cet identifiant est déjà utilisé.");
            return false;
        }
        if (a.amount() == null || a.amount().signum() <= 0 || a.amount().compareTo(MOST) > 0 || a.amount().stripTrailingZeros().scale() > 3) {
            throw new BadRequestException("AMOUNT_REQUIRED", "Indiquez le montant demandé.");
        }
        String reason = a.reason() == null || a.reason().isBlank() ? null : a.reason().trim();
        if (reason != null && reason.length() > 500) throw new BadRequestException("NOTE_TOO_LONG", "Le motif a 500 caractères au plus.");
        // DA1: only a box this person holds now; another one does not exist for them.
        boolean mine = a.boxId() != null && !jdbc.queryForList("""
                select 1 from cash_pot p where p.id = ? and p.org_id = ? and p.holder_id = ? and p.active and p.type not in ('BANK', 'CURRENT') and hydra_sees_pot(p.id, ?)
                """, a.boxId(), me.getOrgId(), me.getId(), me.getId()).isEmpty();
        if (!mine) throw new ResourceNotFoundException("POT_NOT_FOUND", "Cette caisse n'est plus la vôtre. Voyez avec le bureau.");
        Instant captured = a.capturedAt() == null ? Instant.now() : a.capturedAt();
        try {
            int added = jdbc.update("""
                    insert into money_request (id, org_id, pot_id, project_id, amount, reason, asked_by, captured_at, phone_id)
                    values (?, ?, ?, (select j.id from project j where j.id = ? and j.org_id = ?), ?, ?, ?, least(?, now()), ?) on conflict (id) do nothing
                    """, a.id(), me.getOrgId(), a.boxId(), a.projectId(), me.getOrgId(), a.amount(), reason, me.getId(), Timestamp.from(captured), a.phoneId());
            if (added == 0) return false;
        } catch (DuplicateKeyException e) {
            throw new BusinessRuleException("MONEY_ALREADY_ASKED", "Une demande attend déjà pour cette caisse. Attendez la réponse du bureau.");
        }
        audit.log("MONEY_REQUESTED", "money_request", a.id(), "{\"amount\":" + a.amount() + "}");
        return true;
    }

    /** DA3: prepares the transfer to the box. {@link #send} then tries to send it. */
    @Transactional
    public UUID grant(Authentication auth, UUID id, Answer a) {
        AppUser me = me(auth);
        Waiting w = waiting(me, id);
        UUID from = a == null ? null : a.fromPotId();
        if (from == null || from.equals(w.potId())) throw new BadRequestException("REQUEST_SOURCE", "Choisissez le compte qui envoie l'argent.");
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from cash_pot where id = ? and org_id = ? and active) and hydra_sees_pot(?, ?)",
                Boolean.class, from, me.getOrgId(), from, me.getId()))) {
            throw new ResourceNotFoundException("POT_NOT_FOUND", "Compte introuvable");
        }
        BigDecimal amount = a.amount() == null ? w.amount() : a.amount();
        if (amount.signum() <= 0) throw new BadRequestException("AMOUNT_REQUIRED", "Indiquez le montant à envoyer.");
        UUID movement = cash.createMovement(auth, new CreateMovementRequest("TRANSFER", amount, LocalDate.now(TUNIS), from, w.potId(), null, null,
                "Demande d'argent — " + w.potName(), w.reason(), null, null, null, null, null, null, null, null, null, null, null, "INTERNAL")).id();
        jdbc.update("update money_request set status = 'SENT', decided_by = ?, decided_at = now(), movement_id = ? where id = ?", me.getId(), movement, id);
        audit.log("MONEY_REQUEST_GRANTED", "money_request", id, "{\"asked\":" + w.amount() + ",\"amount\":" + amount + ",\"movement\":\"" + movement + "\"}");
        return movement;
    }

    /** The rules of any transfer apply: a refusal here leaves the transfer prepared, for a second person. */
    @Transactional
    public void send(Authentication auth, UUID movement) { cash.postMovement(auth, movement, false); }

    @Transactional
    public void refuse(Authentication auth, UUID id, Refusal r) {
        AppUser me = me(auth);
        waiting(me, id);
        jdbc.update("update money_request set status = 'REFUSED', decided_by = ?, decided_at = now(), refuse_reason = ?, refuse_code = ? where id = ?", me.getId(), r.text(Refusal.To.MONEY), r.code(), id);
        voices.keep(me, id, r);
        audit.log("MONEY_REQUEST_REFUSED", "money_request", id, "{}");
    }

    /** DA4: seen by who sees the box, answered once, and never by the person who asked, except the gérant. */
    private Waiting waiting(AppUser me, UUID id) {
        Waiting w = jdbc.query("""
                select r.pot_id, p.name, r.amount, r.reason, r.asked_by, r.status from money_request r join cash_pot p on p.id = r.pot_id
                 where r.id = ? and r.org_id = ? and hydra_sees_pot(r.pot_id, ?) for update of r
                """, (rs, i) -> new Waiting(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), rs.getString(4), rs.getObject(5, UUID.class), rs.getString(6)),
                id, me.getOrgId(), me.getId()).stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("REQUEST_NOT_FOUND", "Demande introuvable"));
        if (!"PENDING".equals(w.status())) throw new BusinessRuleException("REQUEST_DECIDED", "Une autre personne a déjà répondu à cette demande.");
        if (w.askedBy().equals(me.getId()) && !Boolean.TRUE.equals(me.getIsOwner())) throw new BusinessRuleException("OWN_REQUEST", "Une autre personne doit répondre à votre demande.");
        return w;
    }

    private AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(); }
}
