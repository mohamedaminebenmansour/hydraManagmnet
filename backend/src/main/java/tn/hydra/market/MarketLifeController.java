package tn.hydra.market;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * T88 (docs/modules/market/vie-du-decompte.md §6): the life of the client bills. HTTP only; the market page itself (GET /api/markets/{id}) carries the result.
 *   POST   /api/markets/decomptes/{did}/steps            a step and its date: FILED, RETURNED, ACCEPTED, SENT
 *   DELETE /api/markets/steps/{sid}                      take the last step back
 *   PUT    /api/markets/{id}/receipts/{movement}/places  which bills this receipt pays (empty = the oldest first)
 *   PUT    /api/markets/{id}/delays                      how long the client may take
 */
@RestController
@RequestMapping("/api/markets")
public class MarketLifeController {

    private static final String STEPS = "hasAuthority('PERM_MARKET_READ') and hasAnyAuthority('PERM_MARKET_WRITE', 'PERM_CASH_DRAFT')";
    private static final String PLACE = "hasAuthority('PERM_MARKET_READ') and hasAnyAuthority('PERM_MARKET_ISSUE', 'PERM_CASH_DRAFT')";

    private final MarketAccess access;
    private final MarketLifeService life;

    public MarketLifeController(MarketAccess access, MarketLifeService life) {
        this.access = access;
        this.life = life;
    }

    @PostMapping("/decomptes/{did}/steps")
    @PreAuthorize(STEPS)
    public ResponseEntity<Void> say(@PathVariable UUID did, @RequestBody MarketLifeService.StepRequest body, Authentication auth) {
        life.say(access.me(auth), did, body);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/steps/{sid}")
    @PreAuthorize(STEPS)
    public ResponseEntity<Void> cancel(@PathVariable UUID sid, Authentication auth) {
        life.cancel(access.me(auth), sid);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}/receipts/{movement}/places")
    @PreAuthorize(PLACE)
    public ResponseEntity<Void> place(@PathVariable UUID id, @PathVariable UUID movement, @RequestBody List<MarketLifeService.PlaceRequest> body, Authentication auth) {
        life.place(access.me(auth), id, movement, body);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/{id}/delays")
    @PreAuthorize(STEPS)
    public ResponseEntity<Void> delays(@PathVariable UUID id, @RequestBody MarketLifeService.DelaysRequest body, Authentication auth) {
        life.delays(access.me(auth), id, body);
        return ResponseEntity.noContent().build();
    }
}
