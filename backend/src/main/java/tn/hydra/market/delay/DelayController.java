package tn.hydra.market.delay;

import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.market.MarketAccess;

import java.util.Map;
import java.util.UUID;

/** T94: the contract card, the clock and the service orders of a market. HTTP only. */
@RestController
@RequestMapping("/api/markets/{id}")
public class DelayController {

    private static final String READ = "hasAuthority('PERM_MARKET_READ')";
    private static final String WRITE = "hasAuthority('PERM_MARKET_READ') and hasAuthority('PERM_MARKET_WRITE')";

    private final MarketAccess access;
    private final DelayQuery query;
    private final DelayService service;

    public DelayController(MarketAccess access, DelayQuery query, DelayService service) {
        this.access = access;
        this.query = query;
        this.service = service;
    }

    @GetMapping("/delay")
    @PreAuthorize(READ)
    public DelayQuery.Delay read(@PathVariable UUID id, Authentication auth) {
        return query.read(access.me(auth), id);
    }

    @PutMapping("/card")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> card(@PathVariable UUID id, @RequestBody DelayQuery.Card body, Authentication auth) {
        service.saveCard(access.me(auth), id, body);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(value = "/orders", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(WRITE)
    public Map<String, UUID> add(@PathVariable UUID id, @RequestPart("order") DelayService.OrderRequest order, @RequestPart(value = "file", required = false) MultipartFile file, Authentication auth) {
        return Map.of("id", service.addOrder(auth, access.me(auth), id, order, file));
    }

    @PostMapping("/orders/{oid}/cancel")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> cancel(@PathVariable UUID id, @PathVariable UUID oid, @RequestBody StopService.CancelRequest body, Authentication auth) {
        service.cancelOrder(access.me(auth), id, oid, body.reason());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/orders/{oid}/reserves")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> reserves(@PathVariable UUID id, @PathVariable UUID oid, @RequestBody DelayService.ReservesRequest body, Authentication auth) {
        service.reserves(access.me(auth), id, oid, body.on(), Boolean.TRUE.equals(body.none()));
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/orders/{oid}/file")
    @PreAuthorize(READ)
    public ResponseEntity<Resource> file(@PathVariable UUID id, @PathVariable UUID oid, Authentication auth) {
        return StopController.send(query.file(access.me(auth), id, oid));
    }
}
