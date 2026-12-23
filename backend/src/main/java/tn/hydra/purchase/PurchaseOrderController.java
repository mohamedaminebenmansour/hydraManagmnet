package tn.hydra.purchase;

import org.springframework.security.access.prepost.PreAuthorize;
import tn.hydra.history.Editions;
import tn.hydra.history.ChangeHistoryService;
import org.springframework.web.bind.annotation.*;
import org.springframework.security.core.Authentication;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Bon de Commande (BC) REST API — Part 2.1.
 *
 * <p>Two-layer security (mirrors {@code StockController}):
 * <ul>
 *   <li>L1: {@code @PreAuthorize} on every endpoint (HTTP-layer)</li>
 *   <li>L2: {@code PurchaseOrderService.requirePermission} + {@code requireProjectVisible}
 *       (service-layer, IDOR-safe)</li>
 * </ul>
 *
 * <p>JSON errors via {@code GlobalExceptionHandler}:
 * {@code BusinessRuleException}→409, {@code ResourceNotFound}→404,
 * {@code BadRequest}→400, {@code AccessDeniedException}→403.
 *
 * <p>Endpoints:
 * <pre>
 *   POST   /api/purchase-orders                     create BC + initial lines (PURCHASE_WRITE)
 *   GET    /api/purchase-orders?projectId=&status=  list with lineCount (PURCHASE_READ)
 *   GET    /api/purchase-orders/search?q=&status=&projectId=&from=&to=&sort=&page=&size=  F6 filter bar (PURCHASE_READ)
 *   GET    /api/purchase-orders/export?(same filters)  Excel of the filtered rows (PURCHASE_READ)
 *   GET    /api/purchase-orders/{id}                detail with embedded lines (PURCHASE_READ)
 *   PATCH  /api/purchase-orders/{id}                update DRAFT only (PURCHASE_WRITE)
 *   POST   /api/purchase-orders/{id}/lines          add line to DRAFT (PURCHASE_WRITE)
 *   PATCH  /api/purchase-orders/{id}/lines/{lineId} update line in DRAFT (PURCHASE_WRITE)
 *   DELETE /api/purchase-orders/{id}/lines/{lineId} remove line in DRAFT (PURCHASE_WRITE)
 *   POST   /api/purchase-orders/{id}/confirm        DRAFT → CONFIRMED (PURCHASE_WRITE)
 *   POST   /api/purchase-orders/{id}/cancel         DRAFT/CONFIRMED → CANCELLED (PURCHASE_WRITE)
 *   POST   /api/purchase-orders/{id}/correct        F8: CONFIRMED → CANCELLED + new linked DRAFT (PURCHASE_WRITE)
 *   POST   /api/purchase-orders/{id}/documents       link BC PDF document (PURCHASE_WRITE)
 * </pre>
 */
@RestController
@RequestMapping("/api/purchase-orders")
public class PurchaseOrderController {

    private final PurchaseOrderService service;
    private final ChangeHistoryService history;
    private final PurchaseOrderListService listing;
    private final DraftOrderService drafts;
    private final Editions editions;

    public PurchaseOrderController(PurchaseOrderService service, ChangeHistoryService history,
                                   PurchaseOrderListService listing, DraftOrderService drafts, Editions editions) {
        this.editions = editions;
        this.drafts = drafts;
        this.service = service;
        this.history = history;
        this.listing = listing;
    }

    // ── SEARCH + EXPORT (F6, shared filter bar) ──────────────────────────

    @GetMapping("/search")
    @PreAuthorize("hasAuthority('PERM_PURCHASE_READ')")
    public PurchaseOrderListService.BcSearchPage search(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) List<String> status,
            @RequestParam(required = false) UUID projectId,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(
                    iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(
                    iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate to,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "false") boolean toReceive,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size,
            Authentication auth) {
        return listing.search(auth, new PurchaseOrderListService.BcFilter(q, status, projectId, from, to, sort, toReceive),
                page, size);
    }

    @GetMapping("/export")
    @PreAuthorize("hasAuthority('PERM_PURCHASE_READ')")
    public org.springframework.http.ResponseEntity<byte[]> export(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) List<String> status,
            @RequestParam(required = false) UUID projectId,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(
                    iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate from,
            @RequestParam(required = false) @org.springframework.format.annotation.DateTimeFormat(
                    iso = org.springframework.format.annotation.DateTimeFormat.ISO.DATE) java.time.LocalDate to,
            @RequestParam(required = false) String sort,
            @RequestParam(defaultValue = "false") boolean toReceive,
            Authentication auth) {
        byte[] file = listing.export(auth, new PurchaseOrderListService.BcFilter(q, status, projectId, from, to, sort, toReceive));
        return org.springframework.http.ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"commandes.xlsx\"")
                .contentType(org.springframework.http.MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(file);
    }

    // ── CREATE ───────────────────────────────────────────────────────────

    @PostMapping
    @PreAuthorize("hasAuthority('PERM_PURCHASE_WRITE')")
    public PurchaseOrderService.BcResponse create(@RequestBody PurchaseOrderService.CreateBcRequest body,
                                                   Authentication auth) {
        return service.create(auth, body);
    }

    // ── LIST ─────────────────────────────────────────────────────────────

    @GetMapping
    @PreAuthorize("hasAnyAuthority('PERM_PURCHASE_READ', 'PERM_STOCK_MOVE')")
    public PurchaseOrderService.BcPage list(
            @RequestParam(required = false) UUID projectId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false, defaultValue = "0") int page,
            @RequestParam(required = false, defaultValue = "50") int size,
            Authentication auth) {
        return service.list(auth, projectId, status, page, size);
    }

    // ── DETAIL ───────────────────────────────────────────────────────────

    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('PERM_PURCHASE_READ', 'PERM_STOCK_MOVE')")
    public PurchaseOrderService.BcResponse detail(@PathVariable UUID id, Authentication auth) {
        return editions.read(Editions.Kind.ORDER, id, () -> service.detail(auth, id));
    }

    // ── HISTORY (F3) ─────────────────────────────────────────────────────

    @GetMapping("/{id}/history")
    @PreAuthorize("hasAuthority('PERM_PURCHASE_READ')")
    public List<ChangeHistoryService.Entry> history(@PathVariable UUID id, Authentication auth) {
        service.requireReadable(auth, id);
        return history.purchaseOrder(id);
    }

    // ── UPDATE (DRAFT only) ──────────────────────────────────────────────

    @PatchMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_PURCHASE_WRITE')")
    public PurchaseOrderService.BcResponse update(@PathVariable UUID id,
                                                   @RequestBody PurchaseOrderService.UpdateBcRequest body,
                                                   Authentication auth) {
        return editions.save(Editions.Kind.ORDER, id, () -> service.update(auth, id, body));
    }

    /** « Modifier »: the whole draft, header and lines, all or nothing. */
    @PutMapping("/{id}/draft")
    @PreAuthorize("hasAuthority('PERM_PURCHASE_WRITE')")
    public PurchaseOrderService.BcResponse saveDraft(@PathVariable UUID id, @RequestBody DraftOrderService.Draft body, Authentication auth) {
        return editions.save(Editions.Kind.ORDER, id, () -> drafts.save(auth, id, body));
    }

    // ── LINE CRUD (DRAFT only) ───────────────────────────────────────────

    @PostMapping("/{id}/lines")
    @PreAuthorize("hasAuthority('PERM_PURCHASE_WRITE')")
    public PurchaseOrderService.BcLineResponse addLine(@PathVariable UUID id,
                                                        @RequestBody PurchaseOrderService.AddLineRequest body,
                                                        Authentication auth) {
        return editions.save(Editions.Kind.ORDER, id, () -> service.addLine(auth, id, body));
    }

    @PatchMapping("/{id}/lines/{lineId}")
    @PreAuthorize("hasAuthority('PERM_PURCHASE_WRITE')")
    public PurchaseOrderService.BcLineResponse updateLine(@PathVariable UUID id,
                                                           @PathVariable UUID lineId,
                                                           @RequestBody PurchaseOrderService.UpdateLineRequest body,
                                                           Authentication auth) {
        return editions.save(Editions.Kind.ORDER, id, () -> service.updateLine(auth, id, lineId, body));
    }

    @DeleteMapping("/{id}/lines/{lineId}")
    @PreAuthorize("hasAuthority('PERM_PURCHASE_WRITE')")
    public Map<String, Object> removeLine(@PathVariable UUID id, @PathVariable UUID lineId,
                                            Authentication auth) {
        service.removeLine(auth, id, lineId);
        return Map.of("deleted", true);
    }

    // ── STATUS TRANSITIONS ───────────────────────────────────────────────

    @PostMapping("/{id}/confirm")
    @PreAuthorize("hasAuthority('PERM_PURCHASE_WRITE')")
    public PurchaseOrderService.BcResponse confirm(@PathVariable UUID id, Authentication auth) {
        return editions.save(Editions.Kind.ORDER, id, () -> drafts.confirm(auth, id));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('PERM_PURCHASE_WRITE')")
    public PurchaseOrderService.BcResponse cancel(@PathVariable UUID id,
                                                   @RequestBody(required = false) PurchaseOrderService.CancelRequest body,
                                                   Authentication auth) {
        return editions.save(Editions.Kind.ORDER, id, () -> service.cancel(auth, id, body));
    }

    /** F8 (D136): « Corriger » a validated BC — returns the new draft that replaces it. */
    @PostMapping("/{id}/correct")
    @PreAuthorize("hasAuthority('PERM_PURCHASE_WRITE')")
    public PurchaseOrderService.BcResponse correct(@PathVariable UUID id,
                                                    @RequestBody(required = false) PurchaseOrderService.CorrectRequest body,
                                                    Authentication auth) {
        return service.correct(auth, id, body);
    }

    // ── DOCUMENT LINK ────────────────────────────────────────────────────

    @PostMapping("/{id}/documents")
    @PreAuthorize("hasAuthority('PERM_PURCHASE_WRITE')")
    public Map<String, Object> linkDocument(@PathVariable UUID id,
                                              @RequestBody PurchaseOrderService.LinkDocumentRequest body,
                                              Authentication auth) {
        return editions.save(Editions.Kind.ORDER, id, () -> service.linkDocument(auth, id, body));
    }

    /** POST /api/purchase-orders/{id}/close — CONFIRMED → CLOSED (all lines must be MATCHED). */
    @PostMapping("/{id}/close")
    @PreAuthorize("hasAuthority('PERM_PURCHASE_WRITE')")
    public PurchaseOrderService.BcResponse close(@PathVariable UUID id,
                                                  @RequestParam(required = false, defaultValue = "false") boolean force,
                                                  @RequestBody(required = false) PurchaseOrderService.CloseRequest body,
                                                  Authentication auth) {
        return editions.save(Editions.Kind.ORDER, id, () -> service.close(auth, id, force, body));
    }
}
