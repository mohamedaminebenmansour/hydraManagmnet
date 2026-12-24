package tn.hydra.cash;

import tn.hydra.history.Editions;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * Party REST endpoints — directory of sous-traitants / fournisseurs per org.
 *
 * Permission model (seeded in V22__cash_permissions.sql):
 *   PERM_CASH_READ    — list + get parties (parties are part of the cash domain)
 *   PERM_PARTY_MANAGE — create / update / delete parties
 *   PURCHASE_WRITE or INVOICE_WRITE — create a supplier, unless the company switched it off (D219)
 *
 * Base path: /api/parties
 */
@RestController
@RequestMapping("/api/parties")
public class PartyController {

    private final PartyService svc;
    private final PartyDuplicateService duplicates;
    private final Editions editions;
    private final PartyMoneyQuery money;

    public PartyController(PartyService svc, PartyDuplicateService duplicates, Editions editions, PartyMoneyQuery money) {
        this.money = money;
        this.editions = editions;
        this.svc = svc;
        this.duplicates = duplicates;
    }

    // ── F4: one record per real company (CEN-05) ─────────────────────────

    /** GET /api/parties/duplicates/check?name=&taxId= — records that look like the one being created. */
    @GetMapping("/duplicates/check")
    @PreAuthorize("hasAnyAuthority('PERM_PARTY_MANAGE', 'PERM_PURCHASE_WRITE', 'PERM_INVOICE_WRITE')")
    public List<PartyDuplicateService.Candidate> checkDuplicates(
            @RequestParam(required = false, defaultValue = "") String name,
            @RequestParam(required = false) String taxId,
            Authentication auth) {
        return duplicates.candidates(auth, name, taxId);
    }

    /** GET /api/parties/duplicates — groups of likely duplicates with their usage (owner). */
    @GetMapping("/duplicates")
    @PreAuthorize("hasAuthority('PERM_PARTY_ADMIN')")
    public List<PartyDuplicateService.Group> duplicateReport(Authentication auth) {
        return duplicates.report(auth);
    }

    /** POST /api/parties/{id}/merge {mergeIds, reason} — keeps {id}, moves every reference to it (owner). */
    @PostMapping("/{id}/merge")
    @PreAuthorize("hasAuthority('PERM_PARTY_ADMIN')")
    public ResponseEntity<PartyService.PartyResponse> merge(@PathVariable UUID id,
            @RequestBody PartyDuplicateService.MergeRequest req, Authentication auth) {
        duplicates.merge(auth, id, req);
        return ResponseEntity.ok(editions.read(Editions.Kind.PARTY, id, () -> svc.get(auth, id)));
    }

    /** GET /api/parties?type=SUB&includeInactive=false */
    @GetMapping
    @PreAuthorize("hasAnyAuthority('PERM_CASH_READ', 'PERM_PURCHASE_WRITE', 'PERM_INVOICE_WRITE')")
    public ResponseEntity<List<PartyService.PartyResponse>> list(
            @RequestParam(required = false) String type,
            @RequestParam(defaultValue = "false") boolean includeInactive,
            Authentication auth) {
        return ResponseEntity.ok(svc.list(auth, type, includeInactive));
    }

    /** GET /api/parties/{id} */
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('PERM_CASH_READ', 'PERM_PURCHASE_WRITE', 'PERM_INVOICE_WRITE')")
    public ResponseEntity<PartyService.PartyResponse> get(
            @PathVariable UUID id, Authentication auth) {
        return ResponseEntity.ok(svc.get(auth, id));
    }

    /**
     * GET /api/parties/{id}/cash-summary?projectId=optional — fiche tiers money side.
     *
     * <p>Returns: totalPaid (SUM POSTED OUT amount), movementCount,
     * lastMovementDate, and a list of the 10 most recent POSTED OUT
     * movements to this party (deep-linkable to movement detail). The same totals for what
     * it paid us, and which side the page shows (T126).
     */
    @GetMapping("/{id}/cash-summary")
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    public ResponseEntity<PartyMoneyQuery.CashSummary> cashSummary(
            @PathVariable UUID id,
            @RequestParam(required = false) UUID projectId,
            Authentication auth) {
        return ResponseEntity.ok(money.cashSummary(auth, id, projectId));
    }

    /** POST /api/parties — body: { name, type, phone }. Without PARTY_MANAGE: unless the company switched it off (PartyCreationRight). */
    @PostMapping
    @PreAuthorize("hasAnyAuthority('PERM_PARTY_MANAGE', 'PERM_PURCHASE_WRITE', 'PERM_INVOICE_WRITE')")
    public ResponseEntity<PartyService.PartyResponse> create(
            @RequestBody PartyService.CreatePartyRequest req,
            Authentication auth) {
        PartyService.PartyResponse created = svc.create(auth, req);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    /** PUT /api/parties/{id} — body: { name?, type?, phone?, active? } */
    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_PARTY_MANAGE')")
    public ResponseEntity<PartyService.PartyResponse> update(
            @PathVariable UUID id,
            @RequestBody PartyService.UpdatePartyRequest req,
            Authentication auth) {
        return ResponseEntity.ok(editions.save(Editions.Kind.PARTY, id, () -> svc.update(auth, id, req)));
    }

    /** DELETE /api/parties/{id} — soft-deactivate if referenced, hard-delete otherwise. */
    @DeleteMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_PARTY_MANAGE')")
    public ResponseEntity<Void> delete(@PathVariable UUID id, Authentication auth) {
        svc.deleteOrDeactivate(auth, id);
        return ResponseEntity.noContent().build();
    }
}
