package tn.hydra.place;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** T378 « Tranchée » of « Avancement » (docs/modules/line/quantites.md): metres and m³, never an amount. */
@RestController
@RequestMapping("/api/places")
@PreAuthorize("hasAuthority('PERM_SITE_DAY_READ')")
public class TrenchController {

    private final PlaceAccess access;
    private final Trenches trenches;
    private final TrenchSettings settings;

    public TrenchController(PlaceAccess access, Trenches trenches, TrenchSettings settings) {
        this.access = access;
        this.trenches = trenches;
        this.settings = settings;
    }

    /** book: the contract with the client or the subcontract whose sizes are used; absent = the company. */
    @GetMapping("/lines/{id}/trench")
    public Trenches.Trench trench(@PathVariable UUID id, @RequestParam(defaultValue = "SAID") Trenches.What what, @RequestParam(required = false) BigDecimal from, @RequestParam(required = false) BigDecimal to,
                                  @RequestParam(required = false) UUID book, Authentication auth) {
        return trenches.of(access.me(auth), id, what, from, to, book);
    }

    /** The sizes of the company, then of each contract of this chantier that this person may read. */
    @GetMapping("/trench-settings")
    public List<TrenchSettings.Book> settings(@RequestParam UUID projectId, Authentication auth) { return settings.of(access.me(auth), projectId); }

    /** The company: who keeps its settings. A contract: who writes this contract. */
    @PutMapping("/trench-settings")
    @PreAuthorize("hasAnyAuthority('PERM_ORG_SETTINGS', 'PERM_MARKET_WRITE', 'PERM_SUBCONTRACT_WRITE')")
    public List<TrenchSettings.Book> change(@RequestBody TrenchSettings.Write body, Authentication auth) { return settings.change(access.me(auth), body); }
}
