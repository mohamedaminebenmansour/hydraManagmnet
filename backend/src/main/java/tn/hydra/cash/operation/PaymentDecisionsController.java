package tn.hydra.cash.operation;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** GET /api/cash/decisions: the payments waiting for my visa, ready to decide. Whoever is not a valideur gets an empty list, as in « Mes actions ». */
@RestController
public class PaymentDecisionsController {

    private final PaymentDecisions decisions;

    public PaymentDecisionsController(PaymentDecisions decisions) {
        this.decisions = decisions;
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/api/cash/decisions")
    public PaymentDecisions.Page list(Authentication auth, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "10") int size) {
        return decisions.list(auth, page, size);
    }
}
