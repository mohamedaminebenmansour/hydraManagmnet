package tn.hydra.cash.circuit;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * « Qui valide un paiement » (T156), for who configures the circuits.
 *   GET  /api/cash/pay-circuit          the three models, and the one chosen
 *   POST /api/cash/pay-circuit/effect   what a choice would have changed on the payments of the last 30 days; writes nothing
 *   PUT  /api/cash/pay-circuit          the choice; model null = the circuit of before
 */
@RestController
@RequestMapping("/api/cash/pay-circuit")
@PreAuthorize("hasAuthority('PERM_PROCESS_ADMIN')")
public class PayCircuitController {

    private final PayCircuits circuits;

    public PayCircuitController(PayCircuits circuits) {
        this.circuits = circuits;
    }

    @GetMapping
    public PayCircuits.Page page(Authentication auth) { return circuits.page(auth); }

    @PostMapping("/effect")
    public PayCircuits.Effect effect(Authentication auth, @RequestBody PayCircuits.Choice choice) { return circuits.effect(auth, choice); }

    @PutMapping
    public PayCircuits.Page choose(Authentication auth, @RequestBody PayCircuits.Choice choice) { return circuits.choose(auth, choice); }
}
