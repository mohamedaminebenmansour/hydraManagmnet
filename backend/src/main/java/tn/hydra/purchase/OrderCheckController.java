package tn.hydra.purchase;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

/**
 * T103 (docs/modules/purchase/controles-commande.md §5). HTTP only.
 *   GET    /api/purchase-orders/{id}/points   what this draft lacks or repeats
 *   GET    /api/item-needs?projectId=         what the chantier needs of each item · POST add · DELETE /{id}
 */
@RestController
@RequestMapping("/api")
@PreAuthorize("hasAuthority('PERM_PURCHASE_WRITE')")
public class OrderCheckController {

    private final OrderChecks checks;
    private final ItemNeeds needs;

    public OrderCheckController(OrderChecks checks, ItemNeeds needs) {
        this.checks = checks;
        this.needs = needs;
    }

    @GetMapping("/purchase-orders/{id}/points")
    public OrderChecks.Answer points(@PathVariable UUID id, Authentication auth) {
        return checks.look(auth, id);
    }

    @GetMapping("/item-needs")
    public ItemNeeds.Page needs(@RequestParam UUID projectId, Authentication auth) {
        return needs.page(auth, projectId);
    }

    @PostMapping("/item-needs")
    public Map<String, UUID> add(@RequestBody ItemNeeds.Request body, Authentication auth) {
        return Map.of("id", needs.add(auth, body));
    }

    @DeleteMapping("/item-needs/{id}")
    public ResponseEntity<Void> remove(@PathVariable UUID id, Authentication auth) {
        needs.remove(auth, id);
        return ResponseEntity.noContent().build();
    }
}
