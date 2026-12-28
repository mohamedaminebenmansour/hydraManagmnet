package tn.hydra.cash.count;

import org.springframework.http.HttpStatus;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/**
 * V1.4 (D144): the cash box.
 *   GET/PUT /api/cash/pots/{id}/box               fixed float, frequency, last count
 *   POST    /api/cash/pots/{id}/counts            blind count (holder, or the person asked)
 *   POST    /api/cash/pots/{id}/count-requests    ask a surprise count
 *   GET     /api/cash/counts(/export)             list of the counts; POST /{id}/sign, /{id}/cancel
 *   GET     /api/cash/gaps(/export)               list of the gaps; POST /{id}/explain, /{id}/decide
 */
@RestController
@RequestMapping("/api/cash")
public class CashCountController {

    private final CashCountService counts;
    private final CashGapService gaps;
    private final SmallGaps small;
    private final CashCountQuery query;

    public CashCountController(CashCountService counts, CashGapService gaps, CashCountQuery query, SmallGaps small) {
        this.small = small;
        this.counts = counts;
        this.gaps = gaps;
        this.query = query;
    }

    @GetMapping("/pots/{id}/box")
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    public CashCountService.BoxState box(@PathVariable UUID id, Authentication auth) {
        return counts.box(auth, id);
    }

    @PutMapping("/pots/{id}/box")
    @PreAuthorize("hasAuthority('PERM_CASH_POT_MANAGE')")
    public CashCountService.BoxState configure(@PathVariable UUID id, @RequestBody CashCountService.BoxSettings req,
                                               Authentication auth) {
        return counts.configure(auth, id, req);
    }

    @PostMapping("/pots/{id}/counts")
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    @ResponseStatus(HttpStatus.CREATED)
    public CashCountService.CountResult count(@PathVariable UUID id, @RequestBody CashCountService.CountRequest req,
                                              Authentication auth) {
        return counts.count(auth, id, req);
    }

    @PostMapping("/pots/{id}/count-requests")
    @PreAuthorize("hasAuthority('PERM_CASH_POT_MANAGE')")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, UUID> askSurprise(@PathVariable UUID id, @RequestBody CashCountService.SurpriseRequest req,
                                         Authentication auth) {
        return Map.of("id", counts.askSurprise(auth, id, req));
    }

    @GetMapping("/counts")
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    public CashCountQuery.CountPage list(
            @RequestParam(required = false) UUID potId, @RequestParam(required = false) String state,
            @RequestParam(required = false) String kind, @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to, @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return query.counts(auth, new CashCountQuery.Filter(potId, state, kind, from, to, q), page, size);
    }

    @GetMapping("/counts/export")
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    public ResponseEntity<byte[]> exportCounts(
            @RequestParam(required = false) UUID potId, @RequestParam(required = false) String state,
            @RequestParam(required = false) String kind, @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to, @RequestParam(required = false) String q, Authentication auth) {
        return excel(query.exportCounts(auth, new CashCountQuery.Filter(potId, state, kind, from, to, q)), "comptages.xlsx");
    }

    @PostMapping("/counts/{id}/sign")
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void sign(@PathVariable UUID id, @RequestBody CashCountService.SignRequest req, Authentication auth) {
        counts.sign(auth, id, req);
    }

    @PostMapping("/counts/{id}/cancel")
    @PreAuthorize("hasAuthority('PERM_CASH_POT_MANAGE')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@PathVariable UUID id, Authentication auth) {
        counts.cancel(auth, id);
    }

    @GetMapping("/gaps")
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    public CashCountQuery.GapPage gaps(
            @RequestParam(required = false) UUID potId, @RequestParam(required = false) String state,
            @RequestParam(required = false) String decision, @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to, @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return query.gaps(auth, new CashCountQuery.Filter(potId, state, decision, from, to, q), page, size);
    }

    /** T350: the small missing amounts accepted without a decision, per box and per person. Without dates: the last 30 days. */
    @GetMapping("/gaps/small")
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    public SmallGaps.Page small(@RequestParam(required = false) UUID potId, @RequestParam(required = false) LocalDate from,
                                @RequestParam(required = false) LocalDate to, Authentication auth) {
        return small.page(auth, potId, from, to);
    }

    @GetMapping("/gaps/export")
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    public ResponseEntity<byte[]> exportGaps(
            @RequestParam(required = false) UUID potId, @RequestParam(required = false) String state,
            @RequestParam(required = false) String decision, @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to, @RequestParam(required = false) String q, Authentication auth) {
        return excel(query.exportGaps(auth, new CashCountQuery.Filter(potId, state, decision, from, to, q)),
                "ecarts-de-caisse.xlsx");
    }

    @PostMapping("/gaps/{id}/explain")
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void explain(@PathVariable UUID id, @RequestBody CashGapService.ExplainRequest req, Authentication auth) {
        gaps.explain(auth, id, req);
    }

    @PostMapping("/gaps/{id}/decide")
    @PreAuthorize("hasAuthority('PERM_CASH_GAP_DECIDE')")
    public CashGapService.Decided decide(@PathVariable UUID id, @RequestBody CashGapService.DecideRequest req,
                                         Authentication auth) {
        return gaps.decide(auth, id, req);
    }

    private static ResponseEntity<byte[]> excel(byte[] file, String name) {
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"" + name + "\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(file);
    }
}
