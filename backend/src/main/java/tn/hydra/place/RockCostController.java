package tn.hydra.place;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.common.ExcelTable;

import java.time.YearMonth;
import java.util.UUID;

/** T402 « Ce que le rocher a coûté » (docs/modules/line/cout-du-rocher.md): days, metres, machine hours and fuel, never an amount. Who reads the sheets of the chantier reads it. */
@RestController
@RequestMapping("/api/places/rocks/cost")
@PreAuthorize("hasAuthority('PERM_SITE_DAY_READ')")
public class RockCostController {

    private final PlaceAccess access;
    private final RockCost cost;

    public RockCostController(PlaceAccess access, RockCost cost) {
        this.access = access;
        this.cost = cost;
    }

    /** month absent = all the chantier. */
    @GetMapping
    public RockCost.Page page(@RequestParam UUID projectId, @RequestParam(required = false) YearMonth month, Authentication auth) { return cost.of(access.me(auth), projectId, month); }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam UUID projectId, @RequestParam(required = false) YearMonth month, Authentication auth) {
        return ExcelTable.file("cout-du-rocher.xlsx", cost.export(access.me(auth), projectId, month));
    }
}
