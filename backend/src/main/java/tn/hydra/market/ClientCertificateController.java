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

import java.util.Map;
import java.util.UUID;

/** T102 (docs/modules/cash/retenue-a-la-source.md §5): the certificates to receive from the clients. HTTP only. */
@RestController
@RequestMapping("/api/market-certificates")
public class ClientCertificateController {

    private static final String WRITE = "hasAuthority('PERM_MARKET_READ') and hasAnyAuthority('PERM_MARKET_WRITE', 'PERM_CASH_DRAFT')";

    private final MarketAccess access;
    private final ClientCertificates certificates;

    public ClientCertificateController(MarketAccess access, ClientCertificates certificates) {
        this.access = access;
        this.certificates = certificates;
    }

    public record Cancel(String reason) {}

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_MARKET_READ')")
    public ClientCertificates.Board read(Authentication auth) {
        return certificates.board(access.me(auth));
    }

    @GetMapping("/export")
    @PreAuthorize("hasAuthority('PERM_MARKET_READ')")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) String state, Authentication auth) {
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"attestations-a-recevoir.xlsx\"")
                .header("Content-Type", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet").body(certificates.export(access.me(auth), state));
    }

    @PostMapping
    @PreAuthorize(WRITE)
    public Map<String, UUID> receive(@RequestBody ClientCertificates.Received body, Authentication auth) {
        return Map.of("id", certificates.receive(access.me(auth), body));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> cancel(@PathVariable UUID id, @RequestBody Cancel body, Authentication auth) {
        certificates.cancel(access.me(auth), id, body.reason());
        return ResponseEntity.noContent().build();
    }
}
