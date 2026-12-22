package tn.hydra.cash.batch;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.CashService;
import tn.hydra.cash.CashService.CreateMovementRequest;
import tn.hydra.cash.operation.DeliveryRefs;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.numbering.DocumentNumbering;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.field.SiteEntryService;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T25 (docs/modules/cash/caisse-chantier.md CB5–CB7, CB10): validates a relevé in one transaction. Each retained ticket becomes a payment of the box,
 * written and posted by {@link CashService} (the relevé is its visa); the refill is a transfer of exactly the retained total. All or nothing.
 */
@Service
public class BatchValidation {

    /** refill: create the refill (default true). fromPotId: its account, else the usual one. */
    public record Validate(Boolean refill, UUID fromPotId) {}

    public record Result(UUID id, String number, int payments, BigDecimal retained, UUID refillMovementId, String refillState, List<String> warnings) {}

    private final JdbcTemplate jdbc;
    private final BatchQuery query;
    private final CashService cash;
    private final SiteEntryService entries;
    private final DocumentNumbering numbering;
    private final EventLogService audit;
    private final DeliveryRefs deliveries;

    public BatchValidation(JdbcTemplate jdbc, BatchQuery query, CashService cash, SiteEntryService entries, DocumentNumbering numbering,
                           EventLogService audit, DeliveryRefs deliveries) {
        this.deliveries = deliveries;
        this.jdbc = jdbc;
        this.query = query;
        this.cash = cash;
        this.entries = entries;
        this.numbering = numbering;
        this.audit = audit;
    }

    @Transactional
    public Result validate(Authentication auth, UUID id, Validate v) {
        AppUser me = query.me(auth);
        if (!BatchQuery.can(auth, "PERM_CASH_POST")) throw new AccessDeniedException("CASH_POST");
        // Two people at the same moment: the second waits here, then learns it is done (CB5).
        BatchQuery.Facts b = query.facts(id, me.getOrgId(), true);
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select hydra_sees_pot(?, ?)", Boolean.class, b.potId(), me.getId()))) {
            throw new ResourceNotFoundException("BATCH_NOT_FOUND", "Relevé introuvable");
        }
        if (!"DRAFT".equals(b.status())) {
            throw new BusinessRuleException("BATCH_CLOSED", "VALIDATED".equals(b.status()) ? "Ce relevé est déjà validé." : "Ce relevé a été abandonné.");
        }
        BigDecimal cap = query.cap(me.getOrgId());
        List<BatchQuery.Line> lines = query.lines(id, cap);
        Integer files = jdbc.queryForObject("select count(*) from cash_batch_document where batch_id = ?", Integer.class, id);
        for (BatchQuery.Check c : query.checks(auth, me, b, lines, files == null ? 0 : files, cap)) {
            if (!c.ok()) throw new BusinessRuleException("BATCH_" + c.code(), c.text());
        }
        boolean ownCheck = me.getId().equals(b.holderId()) || lines.stream().anyMatch(l -> l.typed() && typedBy(l.id(), me.getId()));
        LocalDate today = LocalDate.now(BatchWords.TUNIS);
        String number = numbering.next(me.getOrgId(), "RC", today.getYear());
        List<UUID> proofs = jdbc.queryForList("select document_id from cash_batch_document where batch_id = ? order by created_at", UUID.class, id);
        boolean advance = "ADVANCE".equals(b.kind());

        BigDecimal total = BigDecimal.ZERO;
        int payments = 0;
        for (BatchQuery.Line l : lines) {
            if (!l.retained()) {
                if (l.entryId() != null) entries.decideInBatch(me, l.entryId(), null, "Refusé dans le relevé " + number + " : " + l.reason());
                continue;
            }
            BigDecimal amount = l.counted();
            String label = l.partyName() != null && !l.label().equals(l.partyName()) ? l.label() + " — " + l.partyName() : l.label();
            UUID back = null;
            if (advance) {
                // CB10: the person brings back the amount as tickets, then the box pays the expense: the box does not change.
                back = cash.createMovement(auth, new CreateMovementRequest("IN", amount, l.date(), null, b.potId(), b.projectId(), b.partyId(),
                        "Justification d'avance — " + label, null, null, null, null, null, "ESPECE", null, number, null, null, null, null, "ADVANCE")).id();
                cash.onProcessCompletedPostMovement(back, me.getId());
            }
            boolean reduced = l.amount() != null && amount.compareTo(l.amount()) < 0;
            UUID out = cash.createMovement(auth, new CreateMovementRequest("OUT", amount, l.date(), b.potId(), null, b.projectId(),
                    advance ? b.partyId() : null, label, "Relevé de caisse " + number, null, reduced ? l.amount() : null, reduced ? amount : null,
                    reduced ? l.reason() : null, "ESPECE", null, number, l.nature(), null, null, null, "REAL")).id();
            if (l.deliveryRefs() != null) deliveries.write(me.getOrgId(), out, DeliveryRefs.read(l.deliveryRefs()));       // BL7, before it is frozen
            for (UUID doc : proofs(l, proofs)) cash.linkProof(out, me.getOrgId(), doc);
            cash.onProcessCompletedPostMovement(out, me.getId());
            jdbc.update("update cash_batch_line set movement_id = ?, back_movement_id = ? where id = ?", out, back, l.id());
            if (l.entryId() != null) entries.decideInBatch(me, l.entryId(), out, null);
            total = total.add(amount);
            payments++;
        }

        UUID refill = null;
        UUID from = null;
        boolean skipped = false;
        if (!advance && total.signum() > 0) {
            if (v != null && Boolean.FALSE.equals(v.refill())) {
                skipped = true;
            } else {
                from = v != null && v.fromPotId() != null ? v.fromPotId() : query.usualSource(b.potId());
                if (from == null || from.equals(b.potId())) throw new BadRequestException("REFILL_SOURCE", "Choisissez le compte qui recharge la caisse.");
                if (!Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from cash_pot where id = ? and org_id = ? and active) and hydra_sees_pot(?, ?)",
                        Boolean.class, from, me.getOrgId(), from, me.getId()))) {
                    throw new ResourceNotFoundException("POT_NOT_FOUND", "Compte de recharge introuvable");
                }
                // CB7: exactly the retained total, never typed. INTERNAL (a transfer is never a cost).
                refill = cash.createMovement(auth, new CreateMovementRequest("TRANSFER", total, today, from, b.potId(), null, null,
                        "Recharge — relevé " + number, "Même montant que les tickets validés", null, null, null, null, null, null, number,
                        null, null, null, null, "INTERNAL")).id();
            }
        }
        jdbc.update("""
                update cash_batch set status = 'VALIDATED', number = ?, validated_by = ?, validated_at = now(), own_check = ?,
                       refill_from_pot_id = ?, refill_movement_id = ?, refill_skipped = ? where id = ?
                """, number, me.getId(), ownCheck, from, refill, skipped, id);
        audit.log("CASH_BATCH_VALIDATED", "cash_batch", id, "{\"number\":\"" + number + "\",\"payments\":" + payments + ",\"retained\":" + total
                + (refill == null ? "" : ",\"refill\":\"" + refill + "\"") + (ownCheck ? ",\"ownCheck\":true" : "") + "}");
        return new Result(id, number, payments, total, refill, refill == null ? (skipped ? "SKIPPED" : "NONE") : "TO_SEND", new ArrayList<>());
    }

    /** CB7: sends the refill that waits. The rules of any transfer apply (T4 second person above the limit, T17 box to count, balance). */
    @Transactional
    public String sendRefill(Authentication auth, UUID id) {
        AppUser me = query.me(auth);
        if (!BatchQuery.can(auth, "PERM_CASH_POST")) throw new AccessDeniedException("CASH_POST");
        BatchQuery.Facts b = query.facts(id, me.getOrgId(), true);
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select hydra_sees_pot(?, ?)", Boolean.class, b.potId(), me.getId()))) {
            throw new ResourceNotFoundException("BATCH_NOT_FOUND", "Relevé introuvable");
        }
        Map<String, Object> m = jdbc.queryForList("""
                select rm.id, rm.status from cash_batch x join cash_movement rm on rm.id = x.refill_movement_id where x.id = ?
                """, id).stream().findFirst().orElseThrow(() -> new BusinessRuleException("NO_REFILL", "Ce relevé n'a pas de recharge à envoyer."));
        if (!"DRAFT".equals(m.get("status"))) throw new BusinessRuleException("REFILL_SENT", "La recharge est déjà envoyée.");
        String status = cash.postMovement(auth, (UUID) m.get("id"), false).status();
        audit.log("CASH_BATCH_REFILL_SENT", "cash_batch", id, "{\"movement\":\"" + m.get("id") + "\",\"status\":\"" + status + "\"}");
        return "IN_TRANSIT".equals(status) ? "ROAD" : "RECEIVED";
    }

    /** The proof of a payment: the photo of the ticket from the terrain, or the photos of the relevé for a typed ticket. */
    private List<UUID> proofs(BatchQuery.Line l, List<UUID> batchFiles) {
        if (l.photoId() != null) return List.of(l.photoId());
        return l.typed() ? batchFiles : List.of();
    }

    private boolean typedBy(UUID lineId, UUID user) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from cash_batch_line where id = ? and typed_by = ?)", Boolean.class, lineId, user));
    }
}
