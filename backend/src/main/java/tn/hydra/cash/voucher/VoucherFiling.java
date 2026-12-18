package tn.hydra.cash.voucher;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import tn.hydra.event.DomainEventService;
import tn.hydra.event.EventType;

import java.util.UUID;

/** Files the final PDF after the payment is saved. If it fails, the payment stays valid and the next opening tries again. */
@Component
public class VoucherFiling {

    private static final Logger log = LoggerFactory.getLogger(VoucherFiling.class);

    private final VoucherService vouchers;

    public VoucherFiling(VoucherService vouchers) {
        this.vouchers = vouchers;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void paid(DomainEventService.Published e) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (e.type() == EventType.CASH_MOVEMENT_POSTED && auth != null) tryToFile(auth, e.subjectId());
    }

    public byte[] open(Authentication auth, UUID movementId) {
        VoucherService.Card c = vouchers.card(auth, movementId);
        if ("PAID".equals(c.state()) && c.documentId() == null) tryToFile(auth, movementId);
        return vouchers.read(auth, movementId);
    }

    private void tryToFile(Authentication auth, UUID movementId) {
        try {
            vouchers.file(auth, movementId);
        } catch (RuntimeException ex) {
            log.warn("Bon pour paiement of movement {} not filed yet: {}", movementId, ex.toString());
        }
    }
}
