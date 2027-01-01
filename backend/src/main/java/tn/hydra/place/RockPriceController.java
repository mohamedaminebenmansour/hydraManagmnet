package tn.hydra.place;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** T401: the price of the rock in the contracts of a chantier. Which article, never how much. */
@RestController
@RequestMapping("/api/rock-prices")
@PreAuthorize("hasAnyAuthority('PERM_MARKET_READ', 'PERM_SUBCONTRACT_READ')")
public class RockPriceController {

    private final PlaceAccess access;
    private final RockPrices prices;

    public RockPriceController(PlaceAccess access, RockPrices prices) {
        this.access = access;
        this.prices = prices;
    }

    @GetMapping
    public RockPrices.Page page(@RequestParam UUID projectId, Authentication auth) { return prices.page(access.me(auth), projectId); }

    /** articleId null: the contract says nothing any more. */
    @PutMapping
    @PreAuthorize("hasAnyAuthority('PERM_MARKET_WRITE', 'PERM_SUBCONTRACT_WRITE')")
    public RockPrices.Page write(@RequestBody RockPrices.Write body, Authentication auth) { return prices.write(access.me(auth), body); }
}
