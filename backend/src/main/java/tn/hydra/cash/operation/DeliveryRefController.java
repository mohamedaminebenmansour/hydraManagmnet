package tn.hydra.cash.operation;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.user.AppUserRepository;

import java.util.UUID;

/** GET /api/cash/movements/{id}/deliveries — the delivery notes of a payment, for who approves it (T37 A4, BL6). */
@RestController
@RequestMapping("/api/cash/movements")
@PreAuthorize("hasAuthority('PERM_CASH_READ')")
public class DeliveryRefController {

    private final DeliveryRefs deliveries;
    private final AppUserRepository users;

    public DeliveryRefController(DeliveryRefs deliveries, AppUserRepository users) {
        this.deliveries = deliveries;
        this.users = users;
    }

    @GetMapping("/{id}/deliveries")
    public DeliveryRefs.View of(@PathVariable UUID id, Authentication auth) {
        return deliveries.of(users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user")), id);
    }
}
