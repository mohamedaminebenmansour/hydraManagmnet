package tn.hydra.cash.ledger;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.CashService;
import tn.hydra.cash.CashService.MovementResponse;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * V1.1 (R3, D139, docs/modules/tresorerie.md T2): money sent to a held cash box arrives only when its holder
 * clicks « Reçu » (or « Reçu en partie »). The gérant may confirm for the holder; it is logged.
 * A partial receipt opens a gap (V1.4, {@code cash_gap}) that the gérant decides.
 */
@Service
public class TransitService {

    public record ConfirmRequest(BigDecimal receivedAmount, String note) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final EventLogService audit;
    private final CashService cash;

    public TransitService(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit, CashService cash) {
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
        this.cash = cash;
    }

    @Transactional
    public MovementResponse confirm(Authentication auth, UUID movementId, ConfirmRequest req) {
        receive(auth, movementId, req);
        return cash.getMovement(auth, movementId);
    }

    /** The same without the operation in the answer: the holder of a box may receive it without the right to read operations (D224). */
    @Transactional
    public void receive(Authentication auth, UUID movementId, ConfirmRequest req) {
        AppUser me = users.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select m.status, m.amount, m.to_pot_id, p.holder_id
                  from cash_movement m join cash_pot p on p.id = m.to_pot_id
                 where m.id = ? and m.org_id = ?
                 for update of m
                """, movementId, me.getOrgId());
        if (rows.isEmpty()) throw new ResourceNotFoundException("MOVEMENT_NOT_FOUND", "Mouvement introuvable");
        Map<String, Object> row = rows.get(0);
        if (!"IN_TRANSIT".equals(row.get("status"))) {
            throw new BusinessRuleException("NOT_IN_TRANSIT",
                    "Ce mouvement n'est pas en transit : il n'y a rien à réceptionner.");
        }
        UUID holder = (UUID) row.get("holder_id");
        boolean owner = Boolean.TRUE.equals(me.getIsOwner());
        if (!me.getId().equals(holder) && !owner) {
            throw new AccessDeniedException("Seul le porteur de la caisse qui reçoit l'argent peut confirmer la réception.");
        }
        BigDecimal amount = (BigDecimal) row.get("amount");
        BigDecimal received = req == null || req.receivedAmount() == null ? amount : req.receivedAmount();
        if (received.signum() < 0 || received.compareTo(amount) > 0) {
            throw new BadRequestException("RECEIVED_AMOUNT_INVALID",
                    "Le montant reçu doit être entre 0 et " + String.format(java.util.Locale.FRANCE, "%,.3f", amount) + " TND.");
        }
        jdbc.update("""
                update cash_movement set status = 'POSTED', received_amount = ?, received_at = now(), received_by = ?
                 where id = ? and org_id = ?
                """, received, me.getId(), movementId, me.getOrgId());
        BigDecimal gap = amount.subtract(received);
        String note = req == null || req.note() == null ? null : req.note().trim();
        if (gap.signum() > 0) {
            jdbc.update("""
                    insert into cash_gap (org_id, pot_id, source, movement_id, holder_id, amount, explanation)
                    values (?, ?, 'TRANSIT', ?, ?, ?, ?)
                    """, me.getOrgId(), row.get("to_pot_id"), movementId, holder, gap.negate(),
                    note == null || note.isEmpty() ? null : note);
        }
        audit.log("CASH_TRANSIT_CONFIRMED", "cash_movement", movementId,
                "{\"received\":" + received + ",\"gap\":" + gap
                        + (owner && !me.getId().equals(holder) ? ",\"ownerForHolder\":true" : "")
                        + (note == null || note.isEmpty() ? "" : ",\"note\":" + json(note)) + "}");
    }

    private static String json(String s) {
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ") + "\"";
    }
}
