package tn.hydra.cash.source;

import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.util.UUID;

/**
 * T57 (docs/modules/cash/source-du-paiement.md): the source of one payment.
 *   GET  /api/cash/movements/{id}/source            what it pays, or why no document says it
 *   PUT  /api/cash/movements/{id}/source/reason     a reason written after the payment
 *   POST /api/cash/movements/{id}/source/document   a document that came after the payment
 */
@RestController
@RequestMapping("/api/cash/movements/{id}/source")
public class PaymentSourceController {

    public record Reason(String reason) {}

    private final PaymentSources sources;
    private final AppUserRepository users;

    public PaymentSourceController(PaymentSources sources, AppUserRepository users) {
        this.sources = sources;
        this.users = users;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    public PaymentSources.View of(@PathVariable UUID id, Authentication auth) {
        return sources.of(me(auth), id, writes(auth));
    }

    @PutMapping("/reason")
    @PreAuthorize("hasAuthority('PERM_CASH_DRAFT')")
    public PaymentSources.View explain(@PathVariable UUID id, @RequestBody Reason body, Authentication auth) {
        sources.explain(me(auth), id, body.reason());
        return of(id, auth);
    }

    @PostMapping(value = "/document", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('PERM_CASH_DRAFT')")
    public PaymentSources.View attach(@PathVariable UUID id, @RequestParam("file") MultipartFile file, Authentication auth) {
        sources.attach(auth, me(auth), id, file);
        return of(id, auth);
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
    }

    private static boolean writes(Authentication auth) {
        return auth.getAuthorities().stream().anyMatch(a -> "PERM_CASH_DRAFT".equals(a.getAuthority()));
    }
}
