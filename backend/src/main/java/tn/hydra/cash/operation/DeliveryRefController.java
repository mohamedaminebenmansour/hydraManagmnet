package tn.hydra.cash.operation;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.cash.batch.OpenAdvance;
import tn.hydra.cash.count.HeldMoney;
import tn.hydra.cash.source.PaymentSources;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** GET /api/cash/movements/{id}/deliveries — the delivery notes of a payment, for who approves it (T37 A4, BL6), and the advance the payee still holds (A2, AP2). */
@RestController
@RequestMapping("/api/cash/movements")
@PreAuthorize("hasAuthority('PERM_CASH_READ')")
public class DeliveryRefController {

    private final DeliveryRefs deliveries;
    private final AppUserRepository users;
    private final OpenAdvance advances;
    private final HeldMoney held;
    private final PaymentSources sources;

    public DeliveryRefController(DeliveryRefs deliveries, AppUserRepository users, OpenAdvance advances, HeldMoney held, PaymentSources sources) {
        this.sources = sources;
        this.held = held;
        this.advances = advances;
        this.deliveries = deliveries;
        this.users = users;
    }

    @GetMapping("/{id}/deliveries")
    public DeliveryRefs.View of(@PathVariable UUID id, Authentication auth) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
        DeliveryRefs.View v = deliveries.of(me, id);
        List<String> warnings = new ArrayList<>(v.warnings());
        advances.onPayment(me, id).ifPresent(warnings::add);
        held.onPayment(me, id).ifPresent(warnings::add);
        if (!v.noNumber()) sources.onPayment(me, id).ifPresent(warnings::add);      // T57: noNumber already gives the reason
        return new DeliveryRefs.View(v.refs(), v.noNumber(), v.reason(), warnings);
    }
}
