package tn.hydra.market;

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
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;
import java.util.UUID;

/**
 * T96 (docs/modules/market/preuves-avant-facturation.md §5). HTTP only.
 *   GET  /api/markets/{id}/signed             the signed attachements and what differs from the décomptes
 *   POST /api/markets/decomptes/{did}/signed  record one · POST /api/markets/signed/{sid}/file its scan · POST …/{sid}/cancel
 */
@RestController
@RequestMapping("/api/markets")
public class SignedAttachmentController {

    private static final String WRITE = "hasAuthority('PERM_MARKET_WRITE')";

    private final SignedAttachment papers;
    private final MarketAccess access;

    public SignedAttachmentController(SignedAttachment papers, MarketAccess access) {
        this.papers = papers;
        this.access = access;
    }

    public record ReasonBody(String reason) {}

    @GetMapping("/{id}/signed")
    @PreAuthorize("hasAuthority('PERM_MARKET_READ')")
    public SignedAttachment.Page page(@PathVariable UUID id, Authentication auth) {
        return papers.page(access.me(auth), id);
    }

    @PostMapping("/decomptes/{did}/signed")
    @PreAuthorize(WRITE)
    public Map<String, UUID> sign(@PathVariable UUID did, @RequestBody SignedAttachment.SignRequest body, Authentication auth) {
        return Map.of("id", papers.sign(access.me(auth), did, body));
    }

    @PostMapping("/signed/{sid}/file")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> file(@PathVariable UUID sid, @RequestParam MultipartFile file, Authentication auth) {
        papers.scan(auth, access.me(auth), sid, file);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/signed/{sid}/cancel")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> cancel(@PathVariable UUID sid, @RequestBody ReasonBody body, Authentication auth) {
        papers.cancel(access.me(auth), sid, body.reason());
        return ResponseEntity.noContent().build();
    }
}
