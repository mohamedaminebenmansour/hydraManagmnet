package tn.hydra.draft;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.common.ExcelTable;
import tn.hydra.market.MarketAccess;

import java.time.LocalDate;
import java.util.UUID;

/**
 * T412 « Égal ou pas » (docs/modules/market/egal.md).
 *   GET /api/month-equal?projectId=&end=          the answer, and the lines that make the difference first
 *   GET /api/month-equal/export?projectId=&end=   the same lines in Excel
 */
@RestController
@RequestMapping("/api/month-equal")
@PreAuthorize("hasAnyAuthority('PERM_MARKET_READ', 'PERM_SUBCONTRACT_READ')")
public class SiteEqualController {

    private final MarketAccess people;
    private final SiteEqual equal;

    public SiteEqualController(MarketAccess people, SiteEqual equal) {
        this.people = people;
        this.equal = equal;
    }

    /** projectId: absent = the first chantier of this person. end: the last day of the work; absent = the month that just ended, then today. */
    @GetMapping
    public SiteEqual.Page page(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end, Authentication auth) { return equal.page(people.me(auth), projectId, end); }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end, Authentication auth) {
        return ExcelTable.file("egal.xlsx", equal.excel(people.me(auth), projectId, end));
    }
}
