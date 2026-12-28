package tn.hydra.purchase.price;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.purchase.match.MatchAccess;

import java.math.BigDecimal;
import java.util.UUID;

/** T37 A8: « À valoriser », the deliveries without a price. */
@RestController
@RequestMapping("/api/purchase-orders/to-price")
public class ToPriceController {

    public record Price(BigDecimal unitPrice) {}

    private final MatchAccess access;
    private final ToPriceQuery query;
    private final ToPriceService prices;

    public ToPriceController(MatchAccess access, ToPriceQuery query, ToPriceService prices) {
        this.access = access;
        this.query = query;
        this.prices = prices;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_PURCHASE_READ')")
    public ToPriceQuery.Page list(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) UUID supplierId,
                                  @RequestParam(required = false) String status, @RequestParam(required = false) String q,
                                  @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return query.page(access.me(auth), new ToPriceQuery.Filter(projectId, supplierId, status, q), page, size);
    }

    @GetMapping("/export")
    @PreAuthorize("hasAuthority('PERM_PURCHASE_READ')")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) UUID supplierId,
                                         @RequestParam(required = false) String status, @RequestParam(required = false) String q, Authentication auth) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("a-valoriser.xlsx").build().toString())
                .body(query.export(access.me(auth), new ToPriceQuery.Filter(projectId, supplierId, status, q)));
    }

    /** No price in the body takes the written price away. */
    @PutMapping("/{lineId}")
    @PreAuthorize("hasAuthority('PERM_PURCHASE_WRITE')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void price(@PathVariable UUID lineId, @RequestBody Price body, Authentication auth) {
        prices.price(auth, access.me(auth), lineId, body.unitPrice());
    }
}
