package tn.hydra.purchase;

import tn.hydra.event.DomainEventService;
import tn.hydra.event.EventType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.PressOnce;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.purchase.match.LineStateQuery;
import tn.hydra.purchase.domain.PurchaseOrder;
import tn.hydra.purchase.domain.PurchaseOrderLine;
import tn.hydra.purchase.domain.PurchaseOrderStatus;
import tn.hydra.purchase.repository.PurchaseOrderLineRepository;
import tn.hydra.purchase.repository.PurchaseOrderRepository;
import tn.hydra.stock.domain.StockItem;
import tn.hydra.stock.repository.StockItemRepository;
import tn.hydra.security.FolderAccessService;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * ============================================================================
 *  PurchaseOrderService — Bon de Commande (BC) lifecycle.
 * ============================================================================
 *
 *  Mirrors {@code StockService} conventions exactly:
 *    - Two-layer security: {@code @PreAuthorize} (HTTP) + {@code requirePermission}
 *      + {@code requireProjectVisible} (service, IDOR-safe).
 *    - DTOs as static nested records.
 *    - Audit events via {@code EventLogService.log()} with hand-rolled JSON
 *      details (same {@code esc} / {@code jsonOrNull} pattern as StockService).
 *    - JSON errors: {@code BusinessRuleException}→409, {@code ResourceNotFound}
 *      →404, {@code BadRequest}→400, {@code @PreAuthorize}→403.
 * ============================================================================
 */
@Service
public class PurchaseOrderService extends PurchaseOrderReads {

    private final EventLogService audit;
    private final DomainEventService domainEvents;
    /** F8: legal number given at validation (D136). */
    private final tn.hydra.common.numbering.DocumentNumbering numbering;

    public PurchaseOrderService(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit,
                                PurchaseOrderRepository pos,
                                PurchaseOrderLineRepository lines,
                                StockItemRepository items,
            DomainEventService domainEvents,
            PurchaseOrderApproval approval,
            tn.hydra.common.numbering.DocumentNumbering numbering, LineStateQuery lineStates, FolderAccessService folders) {
        super(jdbc, users, pos, lines, items, approval, lineStates, folders);
        this.domainEvents = domainEvents;
        this.numbering = numbering;
        this.audit = audit;
    }

    // ══════════════════════════════════════════════════════════════
    //  DTOs (static nested records — matches StockService style)
    // ══════════════════════════════════════════════════════════════

    public record BcLineResponse(UUID id, UUID purchaseOrderId, UUID itemId, String itemName,
                                  BigDecimal qtyOrdered, String uom, BigDecimal unitPrice,
                                  String notes, UUID createdBy, Instant createdAt) {}

    public record BcResponse(UUID id, UUID orgId, UUID projectId, String projectName,
                              UUID supplierPartyId, String supplierName,
                              String status, String reference, LocalDate orderedAt,
                              LocalDate expectedAt, String notes, UUID documentId,
                              UUID createdBy, Instant createdAt, Instant updatedAt,
                              Integer lineCount, List<BcLineResponse> lines,
                              // F8: legal number, and the correction links (« Corriger »)
                              String number, UUID replacesId, String replacesNumber,
                              UUID replacedById, String replacedByNumber,
                              // V1.0 (D138): 30-day total with this supplier on this chantier, only « En visa »
                              BigDecimal approvalCumul) {}

    /** Compact list row — lineCount via single SQL (no N+1); lines omitted. */
    public record BcListRow(UUID id, UUID projectId, String projectName,
                            UUID supplierPartyId, String supplierName,
                            String status, String reference, LocalDate orderedAt,
                            LocalDate expectedAt, UUID createdBy, Instant createdAt,
                            Integer lineCount) {}

    public record BcPage(List<BcListRow> items, long total, int page, int size) {}

    public record CreateBcLineRequest(UUID itemId, BigDecimal qtyOrdered, String uom,
                                      BigDecimal unitPrice, String notes) {}

    public record CreateBcRequest(UUID projectId, UUID supplierPartyId, String reference,
                                   LocalDate orderedAt, LocalDate expectedAt, String notes,
                                   UUID documentId, List<CreateBcLineRequest> lines) {}

    public record UpdateBcRequest(String reference, UUID supplierPartyId, LocalDate orderedAt,
                                  LocalDate expectedAt, String notes, UUID documentId) {}

    public record AddLineRequest(UUID itemId, BigDecimal qtyOrdered, String uom,
                                 BigDecimal unitPrice, String notes) {}

    public record UpdateLineRequest(BigDecimal qtyOrdered, String uom, BigDecimal unitPrice,
                                    String notes) {}

    public record CancelRequest(String reason) {}

    /** F8: « Corriger » a validated BC — the reason is required. */
    public record CorrectRequest(String reason) {}

    public record LinkDocumentRequest(UUID documentId) {}

    // ══════════════════════════════════════════════════════════════
    //  CREATE — POST /api/purchase-orders
    // ══════════════════════════════════════════════════════════════

    @Transactional
    public BcResponse create(Authentication auth, CreateBcRequest req) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "PURCHASE_WRITE", "create-bc");
        PressOnce.check(jdbc, me.getOrgId(), me.getId());
        if (req.projectId() == null) {
            throw new BadRequestException("PROJECT_REQUIRED", "projectId est requis");
        }
        requireProjectVisible(me, req.projectId());

        // Validate supplier (org-scoped party)
        String supplierName = null;
        if (req.supplierPartyId() != null) {
            supplierName = OrderSupplier.name(jdbc, req.supplierPartyId(), me.getOrgId());
        }

        // Validate document access (if provided)
        if (req.documentId() != null) {
            assertDocumentAccessible(me, req.documentId());
        }

        // Build + persist the BC header
        Instant now = Instant.now();
        PurchaseOrder po = new PurchaseOrder();
        po.markNew();
        po.setOrgId(me.getOrgId());
        po.setProjectId(req.projectId());
        po.setSupplierPartyId(req.supplierPartyId());
        po.setStatus(PurchaseOrderStatus.DRAFT);
        po.setReference(req.reference());
        po.setOrderedAt(req.orderedAt() != null ? req.orderedAt() : LocalDate.now());
        requireMonthOpen(me.getOrgId(), req.projectId(), po.getOrderedAt());
        po.setExpectedAt(req.expectedAt());
        po.setNotes(req.notes());
        po.setDocumentId(req.documentId());
        po.setCreatedBy(me.getId());
        po.setCreatedAt(now);
        po.setUpdatedAt(now);
        pos.save(po);

        // Persist lines (validate item + uom)
        List<BcLineResponse> lineResps = new ArrayList<>();
        if (req.lines() != null) {
            for (CreateBcLineRequest lineReq : req.lines()) {
                lineResps.add(createLineInternal(po, lineReq, me, now));
            }
        }

        String projectName = projectName(req.projectId());
        audit.log("STOCK_BC_CREATED", "purchase_order", po.getId(),
                "{\"projectId\":\"" + req.projectId() + "\""
                + ",\"reference\":" + jsonOrNull(po.getReference())
                + ",\"supplierPartyId\":" + (po.getSupplierPartyId() == null ? "null" : "\"" + po.getSupplierPartyId() + "\"")
                + ",\"lineCount\":" + lineResps.size()
                + "}");

        domainEvents.publish(me.getOrgId(), EventType.PURCHASE_ORDER_CREATED, "purchase_order", po.getId(),
                req.projectId(), DomainEventService.payload("purchaseOrderId", po.getId(),
                        "supplierPartyId", po.getSupplierPartyId(), "lineCount", lineResps.size()));

        return toBcResponse(po, projectName, supplierName, lineResps, lineResps.size());
    }

    // ══════════════════════════════════════════════════════════════
    //  PATCH (DRAFT only) — reference / supplierPartyId / dates / notes / documentId
    // ══════════════════════════════════════════════════════════════

    @Transactional
    public BcResponse update(Authentication auth, UUID bcId, UpdateBcRequest req) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "PURCHASE_WRITE", "update-bc");
        PurchaseOrder po = poOrNotFound(me.getOrgId(), bcId);
        requireProjectVisible(me, po.getProjectId());
        assertDraft(po);

        if (req.reference() != null) po.setReference(req.reference().isBlank() ? null : req.reference());
        if (req.supplierPartyId() != null) {
            // Allow clearing by passing a sentinel? We accept any UUID; null stays null.
            OrderSupplier.name(jdbc, req.supplierPartyId(), me.getOrgId());
            po.setSupplierPartyId(req.supplierPartyId());
        }
        if (req.orderedAt() != null && !req.orderedAt().equals(po.getOrderedAt())) {
            requireMonthOpen(me.getOrgId(), po.getProjectId(), req.orderedAt());
            po.setOrderedAt(req.orderedAt());
        }
        po.setExpectedAt(req.expectedAt()); // nullable, can be cleared
        if (req.notes() != null) po.setNotes(req.notes().isBlank() ? null : req.notes());
        if (req.documentId() != null) {
            assertDocumentAccessible(me, req.documentId());
            po.setDocumentId(req.documentId());
        }
        po.setUpdatedAt(Instant.now());
        pos.save(po);

        audit.log("STOCK_BC_UPDATED", "purchase_order", po.getId(),
                "{\"reference\":" + jsonOrNull(po.getReference())
                + ",\"supplierPartyId\":" + (po.getSupplierPartyId() == null ? "null" : "\"" + po.getSupplierPartyId() + "\"")
                + "}");

        return toBcResponse(po, projectName(po.getProjectId()), supplierName(po), loadLines(po), 0);
    }

    // ══════════════════════════════════════════════════════════════
    //  LINE CRUD (DRAFT only)
    // ══════════════════════════════════════════════════════════════

    @Transactional
    public BcLineResponse addLine(Authentication auth, UUID bcId, AddLineRequest req) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "PURCHASE_WRITE", "add-bc-line");
        PressOnce.check(jdbc, me.getOrgId(), me.getId());
        PurchaseOrder po = poOrNotFound(me.getOrgId(), bcId);
        requireProjectVisible(me, po.getProjectId());
        assertDraft(po);
        if (req.qtyOrdered() == null || req.qtyOrdered().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("BC_LINE_QTY_INVALID", "qtyOrdered doit être > 0");
        }
        if (req.uom() == null || req.uom().isBlank()) {
            throw new BadRequestException("BC_LINE_UOM_REQUIRED", "uom est requis");
        }
        BcLineResponse resp = createLineInternal(po, new CreateBcLineRequest(
                req.itemId(), req.qtyOrdered(), req.uom(), req.unitPrice(), req.notes()), me, Instant.now());

        audit.log("STOCK_BC_LINE_ADDED", "purchase_order_line", resp.id(),
                "{\"purchaseOrderId\":\"" + po.getId() + "\""
                + ",\"itemId\":\"" + req.itemId() + "\""
                + ",\"qtyOrdered\":" + req.qtyOrdered()
                + ",\"uom\":" + jsonOrNull(req.uom())
                + "}");
        return resp;
    }

    @Transactional
    public BcLineResponse updateLine(Authentication auth, UUID bcId, UUID lineId, UpdateLineRequest req) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "PURCHASE_WRITE", "update-bc-line");
        PurchaseOrder po = poOrNotFound(me.getOrgId(), bcId);
        requireProjectVisible(me, po.getProjectId());
        assertDraft(po);
        PurchaseOrderLine line = lineOrNotFound(me.getOrgId(), lineId);
        if (!line.getPurchaseOrderId().equals(bcId)) {
            throw new BusinessRuleException("BC_LINE_MISMATCH",
                    "La ligne n'appartient pas à ce bon de commande");
        }
        if (req.qtyOrdered() != null) {
            if (req.qtyOrdered().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BadRequestException("BC_LINE_QTY_INVALID", "qtyOrdered doit être > 0");
            }
            line.setQtyOrdered(req.qtyOrdered());
        }
        if (req.uom() != null && !req.uom().isBlank()) line.setUom(tn.hydra.stock.ItemUnit.of(items.findByIdAndOrgId(line.getItemId(), po.getOrgId()).orElseThrow(), req.uom()));
        if (req.unitPrice() != null) line.setUnitPrice(req.unitPrice());
        if (req.notes() != null) line.setNotes(req.notes().isBlank() ? null : req.notes());
        line.setUpdatedAt(Instant.now());
        lines.save(line);

        audit.log("STOCK_BC_LINE_UPDATED", "purchase_order_line", line.getId(),
                "{\"qtyOrdered\":" + line.getQtyOrdered() + "}");
        return toLineResponse(line);
    }

    @Transactional
    public void removeLine(Authentication auth, UUID bcId, UUID lineId) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "PURCHASE_WRITE", "remove-bc-line");
        PurchaseOrder po = poOrNotFound(me.getOrgId(), bcId);
        requireProjectVisible(me, po.getProjectId());
        assertDraft(po);
        PurchaseOrderLine line = lineOrNotFound(me.getOrgId(), lineId);
        if (!line.getPurchaseOrderId().equals(bcId)) {
            throw new BusinessRuleException("BC_LINE_MISMATCH",
                    "La ligne n'appartient pas à ce bon de commande");
        }
        lines.delete(line);
        audit.log("STOCK_BC_LINE_REMOVED", "purchase_order_line", line.getId(),
                "{\"purchaseOrderId\":\"" + po.getId() + "\"}");
    }

    // ══════════════════════════════════════════════════════════════
    //  CONFIRM / CANCEL
    // ══════════════════════════════════════════════════════════════

    @Transactional
    public BcResponse confirm(Authentication auth, UUID bcId) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "PURCHASE_WRITE", "confirm-bc");
        PurchaseOrder po = poOrNotFound(me.getOrgId(), bcId);
        requireProjectVisible(me, po.getProjectId());
        assertDraft(po);
        // Must have ≥ 1 line
        long lineCount = lines.countByPurchaseOrder(bcId, me.getOrgId());
        if (lineCount == 0) {
            throw new BusinessRuleException("BC_NO_LINES",
                    "Impossible de confirmer un bon de commande sans lignes");
        }
        requireMonthOpen(me.getOrgId(), po.getProjectId(), po.getOrderedAt());
        // F7 (D135): from the visa threshold, the BC waits for its visas (« En visa ») instead of being confirmed.
        if (approval.submit(auth, po)) {
            po.setStatus(PurchaseOrderStatus.PENDING_APPROVAL);
            po.setUpdatedAt(Instant.now());
            pos.save(po);
            return toBcResponse(po, projectName(po.getProjectId()), supplierName(po), loadLines(po), (int) lineCount);
        }
        po.setStatus(PurchaseOrderStatus.CONFIRMED);
        // F8 (D136): the legal number is taken inside this transaction (no gap, no duplicate).
        po.setNumber(numbering.nextOrder(me.getOrgId(), po.getProjectId(), po.getOrderedAt().getYear()));
        po.setUpdatedAt(Instant.now());
        pos.save(po);
        audit.log("STOCK_BC_CONFIRMED", "purchase_order", po.getId(),
                "{\"lineCount\":" + lineCount + ",\"number\":\"" + po.getNumber() + "\"}");
        return toBcResponse(po, projectName(po.getProjectId()), supplierName(po), loadLines(po), (int) lineCount);
    }

    @Transactional
    public BcResponse cancel(Authentication auth, UUID bcId, CancelRequest req) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "PURCHASE_WRITE", "cancel-bc");
        PurchaseOrder po = poOrNotFound(me.getOrgId(), bcId);
        requireProjectVisible(me, po.getProjectId());
        // Cancel allowed from DRAFT, PENDING_APPROVAL (F7: the visa stops) or CONFIRMED
        if (po.getStatus() != PurchaseOrderStatus.DRAFT && po.getStatus() != PurchaseOrderStatus.CONFIRMED
                && po.getStatus() != PurchaseOrderStatus.PENDING_APPROVAL) {
            throw new BusinessRuleException("BC_INVALID_STATUS",
                    "Annulation impossible depuis le statut " + po.getStatus());
        }
        if (po.getStatus() != PurchaseOrderStatus.DRAFT) {
            requireMonthOpen(me.getOrgId(), po.getProjectId(), po.getOrderedAt());
        }
        approval.withdraw(me.getOrgId(), po.getId(), me.getId());     // its visa, or the approval of its new price (D354)
        DeliveryRules.refuseIfReceived(jdbc, me.getOrgId(), po.getId(), "il ne peut plus être annulé. Annulez d'abord la réception, ou clôturez la commande.");
        String reason = req != null && req.reason() != null ? req.reason().trim() : null;
        PurchaseOrderStatus before = po.getStatus();
        po.setStatus(PurchaseOrderStatus.CANCELLED);
        po.setUpdatedAt(Instant.now());
        pos.save(po);
        audit.log("STOCK_BC_CANCELLED", "purchase_order", po.getId(),
                "{\"previousStatus\":\"" + before + "\""
                + ",\"reason\":" + jsonOrNull(reason) + "}");
        return toBcResponse(po, projectName(po.getProjectId()), supplierName(po), loadLines(po), 0);
    }

    // ══════════════════════════════════════════════════════════════
    //  CORRECT — POST /api/purchase-orders/{id}/correct (F8, D136)
    // ══════════════════════════════════════════════════════════════

    /**
     * A validated BC never changes (P12). « Corriger » = the original is cancelled with the reason and a new DRAFT
     * copy (same chantier, supplier, lines; today's date) is created with {@code replaces_id}; the new one gets its own
     * number when validated. Refused once goods were received on it (the BL refer to it).
     */
    @Transactional
    public BcResponse correct(Authentication auth, UUID bcId, CorrectRequest req) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "PURCHASE_WRITE", "correct-bc");
        PurchaseOrder po = poOrNotFound(me.getOrgId(), bcId);
        requireProjectVisible(me, po.getProjectId());
        if (po.getStatus() != PurchaseOrderStatus.CONFIRMED) {
            throw new BusinessRuleException("BC_INVALID_STATUS",
                    "Seul un bon de commande confirmé se corrige ; un brouillon se modifie directement.");
        }
        String reason = req == null || req.reason() == null ? "" : req.reason().trim();
        if (reason.isEmpty()) {
            throw new BadRequestException("REASON_REQUIRED", "Indiquez le motif de la correction.");
        }
        DeliveryRules.refuseIfReceived(jdbc, me.getOrgId(), po.getId(), "il ne peut plus être corrigé.");
        LocalDate today = LocalDate.now();
        requireMonthOpen(me.getOrgId(), po.getProjectId(), po.getOrderedAt());
        requireMonthOpen(me.getOrgId(), po.getProjectId(), today);
        List<BcLineResponse> oldLines = loadLines(po);
        approval.withdraw(me.getOrgId(), po.getId(), me.getId());

        po.setStatus(PurchaseOrderStatus.CANCELLED);
        po.setUpdatedAt(Instant.now());
        pos.save(po);

        Instant now = Instant.now();
        PurchaseOrder copy = new PurchaseOrder();
        copy.markNew();
        copy.setOrgId(me.getOrgId());
        copy.setProjectId(po.getProjectId());
        copy.setSupplierPartyId(po.getSupplierPartyId());
        copy.setStatus(PurchaseOrderStatus.DRAFT);
        copy.setReference(po.getReference());
        copy.setOrderedAt(today);
        copy.setExpectedAt(po.getExpectedAt());
        copy.setNotes(po.getNotes());
        copy.setDocumentId(po.getDocumentId());
        copy.setReplacesId(po.getId());
        copy.setCreatedBy(me.getId());
        copy.setCreatedAt(now);
        copy.setUpdatedAt(now);
        pos.save(copy);
        List<BcLineResponse> newLines = new ArrayList<>();
        for (BcLineResponse l : oldLines) {
            newLines.add(createLineInternal(copy,
                    new CreateBcLineRequest(l.itemId(), l.qtyOrdered(), l.uom(), l.unitPrice(), l.notes()), me, now));
        }
        audit.log("STOCK_BC_CORRECTED", "purchase_order", po.getId(),
                "{\"number\":" + jsonOrNull(po.getNumber()) + ",\"newBcId\":\"" + copy.getId()
                        + "\",\"reason\":" + jsonOrNull(reason) + "}");
        return toBcResponse(copy, projectName(copy.getProjectId()), supplierName(copy), newLines, newLines.size());
    }

    // ══════════════════════════════════════════════════════════════
    //  CLOSE — POST /api/purchase-orders/{id}/close (Part 4.3)
    // ══════════════════════════════════════════════════════════════

    public record CloseRequest(String reason) {}

    /**
     * Close a CONFIRMED BC when all lines are MATCHED.
     * Optional force=true (OWNER/STOCK_ADMIN only) skips the match gate.
     * Audits STOCK_BC_CLOSED with {force, reason, lineCount}.
     */
    @Transactional
    public BcResponse close(Authentication auth, UUID bcId, boolean force, CloseRequest req) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "PURCHASE_WRITE", "close-bc");
        PurchaseOrder po = poOrNotFound(me.getOrgId(), bcId);
        requireProjectVisible(me, po.getProjectId());

        // Status gate: CONFIRMED only
        if (po.getStatus() != PurchaseOrderStatus.CONFIRMED) {
            throw new BusinessRuleException("BC_INVALID_STATUS",
                    "Clôture impossible depuis le statut " + po.getStatus()
                            + " (CONFIRMED requis)");
        }

        // Force gate: only OWNER or STOCK_ADMIN
        if (force) {
            boolean canForce = Boolean.TRUE.equals(me.getIsOwner())
                    || hasPermission(auth, "STOCK_ADMIN");
            if (!canForce) {
                throw new BusinessRuleException("FORBIDDEN",
                        "Forçage de clôture réservé au gérant ou à l'administrateur stock");
            }
        } else {
            // Default: all lines must be MATCHED
            List<String> unmatched = lineStates.ofOrder(me.getOrgId(), bcId).stream().filter(l -> !"MATCHED".equals(l.state()))
                    .map(l -> l.itemName() + " : " + LineStateQuery.word(l.state()).toLowerCase(java.util.Locale.FRENCH)).toList();
            if (!unmatched.isEmpty()) {
                throw new BusinessRuleException("BC_NOT_FULLY_MATCHED",
                        unmatched.size() + " ligne(s) non conforme(s) — "
                                + String.join(", ", unmatched));
            }
        }

        String reason = req != null && req.reason() != null ? req.reason().trim() : null;
        po.setStatus(PurchaseOrderStatus.CLOSED);
        po.setUpdatedAt(Instant.now());
        pos.save(po);
        audit.log("STOCK_BC_CLOSED", "purchase_order", po.getId(),
                "{\"force\":" + force
                + ",\"reason\":" + jsonOrNull(reason) + "}");
        return toBcResponse(po, projectName(po.getProjectId()), supplierName(po), loadLines(po), 0);
    }

    // ══════════════════════════════════════════════════════════════
    //  DOCUMENT LINK — POST /api/purchase-orders/{id}/documents
    // ══════════════════════════════════════════════════════════════

    @Transactional
    public Map<String, Object> linkDocument(Authentication auth, UUID bcId, LinkDocumentRequest req) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "PURCHASE_WRITE", "link-bc-document");
        PurchaseOrder po = poOrNotFound(me.getOrgId(), bcId);
        requireProjectVisible(me, po.getProjectId());
        if (req.documentId() == null) {
            throw new BadRequestException("DOCUMENT_REQUIRED", "documentId est requis");
        }
        assertDocumentAccessible(me, req.documentId());
        // If the BC already has a primary document, refuse (use PATCH to change it).
        if (po.getDocumentId() != null && !po.getDocumentId().equals(req.documentId())) {
            throw new BusinessRuleException("BC_DOCUMENT_ALREADY_LINKED",
                    "Ce bon de commande a déjà un document principal. Utilisez PATCH pour le changer.");
        }
        po.setDocumentId(req.documentId());
        po.setUpdatedAt(Instant.now());
        pos.save(po);
        audit.log("STOCK_BC_DOCUMENT_LINKED", "purchase_order", po.getId(),
                "{\"documentId\":\"" + req.documentId() + "\"}");
        return Map.of("linked", true, "documentId", req.documentId());
    }

    private void assertDraft(PurchaseOrder po) {
        if (po.getStatus() != PurchaseOrderStatus.DRAFT) {
            throw new BusinessRuleException("BC_NOT_DRAFT",
                    "Action impossible : le bon de commande n'est plus en brouillon (statut: "
                            + po.getStatus() + ")");
        }
    }

    private PurchaseOrderLine lineOrNotFound(UUID orgId, UUID lineId) {
        return lines.findByIdAndOrgId(lineId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("BC_LINE_NOT_FOUND",
                        "Ligne de bon de commande introuvable"));
    }

    private BcLineResponse createLineInternal(PurchaseOrder po, CreateBcLineRequest req,
                                                AppUser me, Instant now) {
        // Validate item exists in org
        StockItem item = items.findByIdAndOrgId(req.itemId(), po.getOrgId())
                .orElseThrow(() -> new ResourceNotFoundException("BC_LINE_ITEM_NOT_FOUND",
                        "Article introuvable dans cette organisation"));
        if (req.qtyOrdered() == null || req.qtyOrdered().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("BC_LINE_QTY_INVALID", "qtyOrdered doit être > 0");
        }
        String uom = tn.hydra.stock.ItemUnit.of(item, req.uom());
        PurchaseOrderLine line = new PurchaseOrderLine();
        line.markNew();
        line.setOrgId(po.getOrgId());
        line.setPurchaseOrderId(po.getId());
        line.setItemId(req.itemId());
        line.setQtyOrdered(req.qtyOrdered());
        line.setUom(uom);
        line.setUnitPrice(req.unitPrice());
        line.setNotes(req.notes());
        line.setCreatedBy(me.getId());
        line.setCreatedAt(now);
        line.setUpdatedAt(now);
        lines.save(line);
        return new BcLineResponse(line.getId(), po.getId(), req.itemId(), item.getName(),
                line.getQtyOrdered(), uom, req.unitPrice(), req.notes(), me.getId(), now);
    }

    /** F8 (BR-X-16): a closed month refuses a BC dated in it — same rule as the database trigger. */
    private void requireMonthOpen(UUID orgId, UUID projectId, LocalDate day) {
        Boolean closed = jdbc.queryForObject("select hydra_month_closed(?, ?, ?)", Boolean.class, orgId, projectId, day);
        if (Boolean.TRUE.equals(closed)) {
            throw new BusinessRuleException("PERIOD_CLOSED", "Le mois de "
                    + tn.hydra.common.DayWords.month(day)
                    + " est clôturé : choisissez une date dans un mois ouvert.");
        }
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String jsonOrNull(String s) {
        return s == null ? "null" : "\"" + esc(s) + "\"";
    }
}
