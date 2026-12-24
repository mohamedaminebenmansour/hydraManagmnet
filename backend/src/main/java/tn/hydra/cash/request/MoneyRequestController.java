package tn.hydra.cash.request;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.exception.BadRequestException;
import tn.hydra.common.BusinessRuleException;

import java.util.List;
import java.util.UUID;

/**
 * T130 « Demandes d'argent », the side of the office.
 *   GET  /api/cash/money-requests              waiting first, then the answers of the last 30 days
 *   POST /api/cash/money-requests/{id}/send    prepares and sends the transfer; warning = it waits for a second person
 *   POST /api/cash/money-requests/{id}/refuse  with a reason, read on site
 */
@RestController
@RequestMapping("/api/cash/money-requests")
@PreAuthorize("hasAuthority('PERM_CASH_READ') and hasAuthority('PERM_CASH_POST')")
public class MoneyRequestController {

    public record Refusal(String reason) {}

    public record Sent(UUID movementId, String warning) {}

    private final MoneyRequestQuery query;
    private final MoneyRequestService service;

    public MoneyRequestController(MoneyRequestQuery query, MoneyRequestService service) {
        this.query = query;
        this.service = service;
    }

    @GetMapping
    public List<MoneyRequestQuery.Row> list(Authentication auth) {
        return query.list(auth);
    }

    @PostMapping("/{id}/send")
    public Sent send(@PathVariable UUID id, @RequestBody MoneyRequestService.Answer body, Authentication auth) {
        UUID movement = service.grant(auth, id, body);
        try {
            service.send(auth, movement);
            return new Sent(movement, null);
        } catch (BusinessRuleException | BadRequestException e) {
            return new Sent(movement, "L'envoi est préparé. Il attend : " + e.getMessage());
        }
    }

    @PostMapping("/{id}/refuse")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void refuse(@PathVariable UUID id, @RequestBody Refusal body, Authentication auth) { service.refuse(auth, id, body == null ? null : body.reason()); }
}
