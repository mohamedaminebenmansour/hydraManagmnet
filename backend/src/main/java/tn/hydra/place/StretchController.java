package tn.hydra.place;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.place.StretchChecks.Ask;

import java.util.List;
import java.util.UUID;

/**
 * T379 « À vérifier » of « Avancement » (docs/modules/line/verifier.md): a stretch of a line and all its articles, one decision. Quantities, never an amount.
 *   GET  /api/places/stretches                 what waits on a chantier, and the last ones accepted
 *   GET  /api/places/stretches/group           the simple ones, and why the others stay apart (T436)
 *   POST /api/places/stretches/group           FIELD_CHECK: accepts the simple ones that the person saw
 *   POST /api/places/stretches/{id}/look       the articles with the three figures; writes nothing
 *   POST /api/places/stretches/{id}/accept | /cancel      FIELD_CHECK. To refuse: /api/field-entries/{id}/refuse
 */
@RestController
@RequestMapping("/api/places/stretches")
@PreAuthorize("hasAuthority('PERM_SITE_DAY_READ')")
public class StretchController {

    public record Next(UUID next) {}

    public record Together(List<StretchGroup.Seen> seen) {}

    public record Cancel(String reason) {}

    private final PlaceAccess access;
    private final StretchChecks checks;
    private final StretchDecision decision;
    private final StretchGroup together;

    public StretchController(PlaceAccess access, StretchChecks checks, StretchDecision decision, StretchGroup together) {
        this.access = access;
        this.checks = checks;
        this.decision = decision;
        this.together = together;
    }

    @GetMapping
    public StretchChecks.Page page(@RequestParam UUID projectId, Authentication auth) { return checks.page(access.me(auth), projectId); }

    @GetMapping("/group")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    public StretchGroup.Group group(@RequestParam UUID projectId, Authentication auth) { return together.group(access.me(auth), auth, projectId); }

    @PostMapping("/group")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    public StretchGroup.Result acceptGroup(@RequestBody Together body, Authentication auth) { return together.accept(access.me(auth), auth, body.seen()); }

    @PostMapping("/{id}/look")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    public StretchChecks.Stretch look(@PathVariable UUID id, @RequestBody(required = false) Ask body, Authentication auth) { return checks.look(access.me(auth), auth, id, body); }

    @PostMapping("/{id}/accept")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    public Next accept(@PathVariable UUID id, @RequestBody Ask body, Authentication auth) { return new Next(decision.accept(access.me(auth), auth, id, body)); }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    public ResponseEntity<Void> cancel(@PathVariable UUID id, @RequestBody Cancel body, Authentication auth) {
        decision.cancel(access.me(auth), auth, id, body.reason());
        return ResponseEntity.noContent().build();
    }
}
