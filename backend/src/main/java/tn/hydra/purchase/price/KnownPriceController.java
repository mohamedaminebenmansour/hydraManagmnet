package tn.hydra.purchase.price;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.purchase.match.MatchAccess;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** T37 A9: the known prices of a supplier, asked while an order is written and shown to who confirms it. */
@RestController
public class KnownPriceController {

    private final MatchAccess access;
    private final KnownPriceQuery prices;

    public KnownPriceController(MatchAccess access, KnownPriceQuery prices) {
        this.access = access;
        this.prices = prices;
    }

    @GetMapping("/api/purchase-orders/known-prices")
    @PreAuthorize("hasAuthority('PERM_PURCHASE_READ')")
    public List<KnownPriceQuery.KnownPrice> list(@RequestParam UUID supplierId, @RequestParam List<UUID> itemIds,
                                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate on,
                                                 @RequestParam(required = false) UUID except, Authentication auth) {
        return prices.of(access.me(auth), new KnownPriceQuery.Ask(supplierId, itemIds, on, except));
    }
}
