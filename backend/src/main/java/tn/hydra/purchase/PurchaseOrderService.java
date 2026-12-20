package tn.hydra.purchase;

import tn.hydra.event.DomainEventService;
import tn.hydra.event.EventType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.purchase.domain.PurchaseOrder;
import tn.hydra.purchase.domain.PurchaseOrderLine;
import tn.hydra.purchase.domain.PurchaseOrderStatus;
import tn.hydra.purchase.repository.PurchaseOrderLineRepository;
import tn.hydra.purchase.repository.PurchaseOrderRepository;
import tn.hydra.stock.domain.StockItem;
import tn.hydra.stock.repository.StockItemRepository;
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
 *
 *  Part 2.1 scope: BC + lines + confirm/cancel + optional document link.
 *  No BL, no three-way match, no stock_move wiring (deferred to 2.2).
 * ============================================================================
 */
@Service
public class PurchaseOrderService {

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final EventLogService audit;
    private final PurchaseOrderRepository pos;
    private final PurchaseOrderLineRepository lines;
    private final StockItemRepository items;

    private final DomainEventService domainEvents;

    /** F7: visa of a BC above the threshold (D135). */
    private final PurchaseOrderApproval approval;
    /** F8: legal number given at validation (D136). */
    private final tn.hydra.common.numbering.DocumentNumbering numbering;

    public PurchaseOrderService(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit,
                                PurchaseOrderRepository pos,
                                PurchaseOrderLineRepository lines,
                                StockItemRepository items,
            DomainEventService domainEvents,
            PurchaseOrderApproval approval,
            tn.hydra.common.numbering.DocumentNumbering numbering) {
        this.domainEvents = domainEvents;
        this.approval = approval;
        this.numbering = numbering;
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
        this.pos = pos;
        this.lines = lines;
        this.items = items;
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

    // ── Match DTOs (Part 2.3 — read-only soft match) ──────────────────────
    public record BcLineMatchRow(UUID bcLineId, UUID bcId, String bcReference,
                                  UUID itemId, String itemName, String uom,
                                  java.math.BigDecimal qtyOrdered, java.math.BigDecimal qtyReceived,
                                  java.math.BigDecimal qtyInStockMoves,
                                  java.math.BigDecimal qtyInvoiced, String status) {}
    public record MatchPage(List<BcLineMatchRow> items, long total, int page, int size) {}

    // ══════════════════════════════════════════════════════════════
    //  CREATE — POST /api/purchase-orders
    // ══════════════════════════════════════════════════════════════

    @Transactional
    public BcResponse create(Authentication auth, CreateBcRequest req) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "PURCHASE_WRITE", "create-bc");
        if (req.projectId() == null) {
            throw new BadRequestException("PROJECT_REQUIRED", "projectId est requis");
        }
        requireProjectVisible(me, req.projectId());

        // Validate supplier (org-scoped party)
        String supplierName = null;
        if (req.supplierPartyId() != null) {
            supplierName = validateSupplier(req.supplierPartyId(), me.getOrgId());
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
    //  LIST — GET /api/purchase-orders?projectId=&status=&page=&size=
    // ══════════════════════════════════════════════════════════════

    public BcPage list(Authentication auth, UUID projectId, String statusStr, int page, int size) {
        AppUser me = currentUser(auth);
        String receives = PurchaseOrderAccess.receiveOnly(hasPermission(auth, "PURCHASE_READ"), me, hasPermission(auth, "STOCK_MOVE"));
        if (page < 0) page = 0;
        if (size <= 0 || size > 200) size = 50;

        // IDOR-safe project filter: owner sees all; non-owner only their projects
        if (projectId != null) {
            requireProjectVisible(me, projectId);
        }

        PurchaseOrderStatus statusFilter = parseStatus(statusStr); // null = all

        // Build the query — single SQL with subquery for lineCount (no N+1)
        StringBuilder sql = new StringBuilder("""
                select po.id, po.project_id, p.name as project_name,
                       po.supplier_party_id, party.name as supplier_name,
                       po.status::text as status, po.reference, po.ordered_at, po.expected_at,
                       po.created_by, po.created_at,
                       (select count(*) from purchase_order_line l where l.purchase_order_id = po.id) as line_count
                from purchase_order po
                join project p on p.id = po.project_id
                left join party on party.id = po.supplier_party_id
                where po.org_id = ?
                """);
        List<Object> args = new ArrayList<>();
        args.add(me.getOrgId());

        if (projectId != null) {
            sql.append(" and po.project_id = ? ");
            args.add(projectId);
        }
        if (statusFilter != null) {
            sql.append(" and po.status = ?::text ");
            args.add(statusFilter.name());
        }
        // Non-owner: only BCs on projects they can see
        if (!Boolean.TRUE.equals(me.getIsOwner())) {
            sql.append(receives);
            args.add(me.getId());
        }
        sql.append(" order by po.ordered_at desc, po.created_at desc limit ? offset ?");
        args.add(size);
        args.add(page * size);

        List<Map<String, Object>> rows = jdbc.queryForList(sql.toString(), args.toArray());
        List<BcListRow> items = rows.stream().map(r -> new BcListRow(
                (UUID) r.get("id"),
                (UUID) r.get("project_id"),
                (String) r.get("project_name"),
                (UUID) r.get("supplier_party_id"),
                (String) r.get("supplier_name"),
                (String) r.get("status"),
                (String) r.get("reference"),
                ((java.sql.Date) r.get("ordered_at")).toLocalDate(),
                r.get("expected_at") != null ? ((java.sql.Date) r.get("expected_at")).toLocalDate() : null,
                (UUID) r.get("created_by"),
                toInstant(r.get("created_at")),
                ((Number) r.get("line_count")).intValue()
        )).toList();

        // Total count (for pagination)
        StringBuilder countSql = new StringBuilder(
                "select count(*) from purchase_order po where po.org_id = ? ");
        List<Object> countArgs = new ArrayList<>();
        countArgs.add(me.getOrgId());
        if (projectId != null) {
            countSql.append(" and po.project_id = ? ");
            countArgs.add(projectId);
        }
        if (statusFilter != null) {
            countSql.append(" and po.status = ?::text ");
            countArgs.add(statusFilter.name());
        }
        if (!Boolean.TRUE.equals(me.getIsOwner())) {
            countSql.append(receives);
            countArgs.add(me.getId());
        }
        Long total = jdbc.queryForObject(countSql.toString(), Long.class, countArgs.toArray());
        if (total == null) total = 0L;

        return new BcPage(items, total, page, size);
    }

    // ══════════════════════════════════════════════════════════════
    //  DETAIL — GET /api/purchase-orders/{id}
    // ══════════════════════════════════════════════════════════════

    public BcResponse detail(Authentication auth, UUID bcId) {
        AppUser me = currentUser(auth);
        boolean prices = Boolean.TRUE.equals(me.getIsOwner()) || hasPermission(auth, "PURCHASE_READ");
        PurchaseOrder po = poOrNotFound(me.getOrgId(), bcId);
        requireProjectVisible(me, po.getProjectId());
        return PurchaseOrderAccess.forReader(toBcResponse(po, projectName(po.getProjectId()), supplierName(po), loadLines(po), 0), prices);
    }

    /** F3: same access rule as {@link #detail}; 404 for another company's BC. */
    public void requireReadable(Authentication auth, UUID bcId) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "PURCHASE_READ", "bc-history");
        PurchaseOrder po = poOrNotFound(me.getOrgId(), bcId);
        requireProjectVisible(me, po.getProjectId());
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
            validateSupplier(req.supplierPartyId(), me.getOrgId());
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
        if (req.uom() != null && !req.uom().isBlank()) line.setUom(req.uom());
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
        po.setNumber(numbering.next(me.getOrgId(), "BC", po.getOrderedAt().getYear()));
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
        if (po.getStatus() == PurchaseOrderStatus.PENDING_APPROVAL) {
            approval.withdraw(me.getOrgId(), po.getId(), me.getId());
        }
        String reason = req != null && req.reason() != null ? req.reason().trim() : null;
        po.setStatus(PurchaseOrderStatus.CANCELLED);
        po.setUpdatedAt(Instant.now());
        pos.save(po);
        audit.log("STOCK_BC_CANCELLED", "purchase_order", po.getId(),
                "{\"previousStatus\":\"" + (po.getStatus() == PurchaseOrderStatus.CANCELLED ? "DRAFT/CONFIRMED" : po.getStatus()) + "\""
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
        Integer received = jdbc.queryForObject(
                "select count(*) from bon_livraison where bc_id = ? and org_id = ? and status <> 'CANCELLED'",
                Integer.class, po.getId(), me.getOrgId());
        if (received != null && received > 0) {
            throw new BusinessRuleException("BC_RECEIVED",
                    "Des marchandises ont déjà été réceptionnées sur ce bon de commande : il ne peut plus être corrigé.");
        }
        LocalDate today = LocalDate.now();
        requireMonthOpen(me.getOrgId(), po.getProjectId(), po.getOrderedAt());
        requireMonthOpen(me.getOrgId(), po.getProjectId(), today);
        List<BcLineResponse> oldLines = loadLines(po);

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
            List<BcLineMatchRow> matchRows;
            try {
                matchRows = matchForBc(auth, bcId);
            } catch (Exception e) {
                throw new BusinessRuleException("BC_MATCH_CHECK_FAILED",
                        "Vérification du rapprochement impossible — " + e.getMessage());
            }
            List<String> unmatched = new ArrayList<>();
            for (BcLineMatchRow row : matchRows) {
                if (!"MATCHED".equals(row.status())) {
                    unmatched.add(row.itemName() + " : " + row.status());
                }
            }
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

    // ══════════════════════════════════════════════════════════════
    //  MATCH (Part 2.3 — read-only soft match, never blocks payments)
    // ══════════════════════════════════════════════════════════════

    public MatchPage matchOverview(Authentication auth, UUID projectId, String statusFilter, int page, int size) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "PURCHASE_READ", "match-overview");
        if (page < 0) page = 0;
        if (size <= 0 || size > 200) size = 50;
        if (projectId != null) requireProjectVisible(me, projectId);

        StringBuilder sql = new StringBuilder(
            "select pol.id as bc_line_id, pol.purchase_order_id as bc_id, po.reference as bc_reference, " +
            "pol.item_id, i.name as item_name, i.uom, pol.qty_ordered, " +
            "coalesce(sum(bll.qty_received), 0) as qty_received, " +
            "coalesce((select sum(sm.qty) from stock_move sm where sm.bc_line_id = pol.id and sm.move_type = 'IN'), 0) as qty_in_stock_moves, " +
            "coalesce((select sum(fl.qty) from facture_line fl join facture f on f.id = fl.facture_id where fl.bc_line_id = pol.id and f.org_id = pol.org_id and f.status = 'VALIDATED'), 0) as qty_invoiced " +
            "from purchase_order_line pol " +
            "join purchase_order po on po.id = pol.purchase_order_id " +
            "join stock_item i on i.id = pol.item_id " +
            "left join bon_livraison_line bll on bll.bc_line_id = pol.id " +
            "and exists (select 1 from bon_livraison bl where bl.id = bll.bon_livraison_id and bl.org_id = pol.org_id and bl.status = 'POSTED') " +
            "where pol.org_id = ? ");
        List<Object> args = new ArrayList<>();
        args.add(me.getOrgId());
        if (projectId != null) { sql.append(" and pol.purchase_order_id in (select id from purchase_order where project_id = ?) "); args.add(projectId); }
        if (!Boolean.TRUE.equals(me.getIsOwner())) {
            sql.append(" and pol.purchase_order_id in (select po2.id from purchase_order po2 where po2.org_id = ? and hydra_sees_project(po2.project_id, ?, 'PURCHASE_READ')) ");
            args.add(me.getOrgId()); args.add(me.getId());
        }
        sql.append(" group by pol.id, pol.purchase_order_id, po.reference, pol.item_id, i.name, i.uom, pol.qty_ordered, pol.created_at");
        sql.append(" order by pol.created_at desc limit ? offset ?");
        args.add(size); args.add(page * size);

        List<Map<String, Object>> rows = jdbc.queryForList(sql.toString(), args.toArray());
        List<BcLineMatchRow> items = rows.stream().map(r -> {
            java.math.BigDecimal qtyOrdered = (java.math.BigDecimal) r.get("qty_ordered");
            java.math.BigDecimal qtyReceived = (java.math.BigDecimal) r.get("qty_received");
            java.math.BigDecimal qtyInStock = (java.math.BigDecimal) r.get("qty_in_stock_moves");
            java.math.BigDecimal qtyInvoiced = (java.math.BigDecimal) r.get("qty_invoiced");
            return new BcLineMatchRow(
                    (UUID) r.get("bc_line_id"),
                    (UUID) r.get("bc_id"),
                    (String) r.get("bc_reference"),
                    (UUID) r.get("item_id"),
                    (String) r.get("item_name"),
                    (String) r.get("uom"),
                    qtyOrdered, qtyReceived, qtyInStock, qtyInvoiced,
                    deriveMatchStatus(qtyOrdered, qtyReceived, qtyInStock, qtyInvoiced));
        }).toList();

        StringBuilder csql = new StringBuilder("select count(*) from purchase_order_line pol where pol.org_id = ? ");
        List<Object> cargs = new ArrayList<>(); cargs.add(me.getOrgId());
        if (projectId != null) { csql.append(" and pol.purchase_order_id in (select id from purchase_order where project_id = ?) "); cargs.add(projectId); }
        if (!Boolean.TRUE.equals(me.getIsOwner())) {
            csql.append(" and pol.purchase_order_id in (select po2.id from purchase_order po2 where po2.org_id = ? and hydra_sees_project(po2.project_id, ?, 'PURCHASE_READ')) ");
            cargs.add(me.getOrgId()); cargs.add(me.getId());
        }
        Long total = jdbc.queryForObject(csql.toString(), Long.class, cargs.toArray());
        if (total == null) total = 0L;
        return new MatchPage(items, total, page, size);
    }

    public List<BcLineMatchRow> matchForBc(Authentication auth, UUID bcId) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "PURCHASE_READ", "match-for-bc");
        PurchaseOrder po = poOrNotFound(me.getOrgId(), bcId);
        requireProjectVisible(me, po.getProjectId());

        List<Map<String, Object>> rows = jdbc.queryForList(
            "select pol.id as bc_line_id, pol.purchase_order_id as bc_id, po.reference as bc_reference, " +
            "pol.item_id, i.name as item_name, i.uom, pol.qty_ordered, " +
            "coalesce(sum(bll.qty_received), 0) as qty_received, " +
            "coalesce((select sum(sm.qty) from stock_move sm where sm.bc_line_id = pol.id and sm.move_type = 'IN'), 0) as qty_in_stock_moves, " +
            "coalesce((select sum(fl.qty) from facture_line fl join facture f on f.id = fl.facture_id where fl.bc_line_id = pol.id and f.org_id = pol.org_id and f.status = 'VALIDATED'), 0) as qty_invoiced " +
            "from purchase_order_line pol " +
            "join purchase_order po on po.id = pol.purchase_order_id " +
            "join stock_item i on i.id = pol.item_id " +
            "left join bon_livraison_line bll on bll.bc_line_id = pol.id " +
            "and exists (select 1 from bon_livraison bl where bl.id = bll.bon_livraison_id and bl.org_id = pol.org_id and bl.status = 'POSTED') " +
            "where pol.org_id = ? and pol.purchase_order_id = ? " +
            "group by pol.id, pol.purchase_order_id, po.reference, pol.item_id, i.name, i.uom, pol.qty_ordered " +
            "order by pol.created_at",
            me.getOrgId(), bcId);

        return rows.stream().map(r -> {
            java.math.BigDecimal qtyOrdered = (java.math.BigDecimal) r.get("qty_ordered");
            java.math.BigDecimal qtyReceived = (java.math.BigDecimal) r.get("qty_received");
            java.math.BigDecimal qtyInStock = (java.math.BigDecimal) r.get("qty_in_stock_moves");
            java.math.BigDecimal qtyInvoiced = (java.math.BigDecimal) r.get("qty_invoiced");
            return new BcLineMatchRow(
                    (UUID) r.get("bc_line_id"),
                    (UUID) r.get("bc_id"),
                    (String) r.get("bc_reference"),
                    (UUID) r.get("item_id"),
                    (String) r.get("item_name"),
                    (String) r.get("uom"),
                    qtyOrdered, qtyReceived, qtyInStock, qtyInvoiced,
                    deriveMatchStatus(qtyOrdered, qtyReceived, qtyInStock, qtyInvoiced));
        }).toList();
    }

    /**
     * Derive the match status from 4 quantities:
     *   qtyOrdered     — BC line
     *   qtyReceived    — POSTED BLs
     *   qtyInStock     — stock_move IN with bc_line_id
     *   qtyInvoiced    — VALIDATED facture lines with bc_line_id
     *
     * Status priority (checked in order):
     *   1. MISSING_BL       — no BL received (qtyReceived == 0)
     *   2. MISSING_FACTURE   — received but no invoice (qtyInvoiced == 0)
     *   3. OVER_INVOICE      — invoiced > ordered (alert; soft, no block)
     *   4. PARTIAL_RECEIVE   — received < ordered
     *   5. PARTIAL_INVOICE   — received >= ordered but invoiced < ordered
     *   6. QTY_MISMATCH      — stock < received (goods received but consumed/missing)
     *   7. MATCHED           — ordered ≈ received ≈ invoiced ≈ in_stock (tolerance 0 for v1)
     */
    private String deriveMatchStatus(java.math.BigDecimal qtyOrdered, java.math.BigDecimal qtyReceived,
                                      java.math.BigDecimal qtyInStock, java.math.BigDecimal qtyInvoiced) {
        if (qtyReceived == null) qtyReceived = java.math.BigDecimal.ZERO;
        if (qtyInStock == null) qtyInStock = java.math.BigDecimal.ZERO;
        if (qtyInvoiced == null) qtyInvoiced = java.math.BigDecimal.ZERO;

        // 1. No BL at all
        if (qtyReceived.compareTo(java.math.BigDecimal.ZERO) == 0) return "MISSING_BL";
        // 2. Received but no invoice
        if (qtyInvoiced.compareTo(java.math.BigDecimal.ZERO) == 0) return "MISSING_FACTURE";
        // 3. Over-invoice (invoiced > ordered) — alert, soft
        if (qtyInvoiced.compareTo(qtyOrdered) > 0) return "OVER_INVOICE";
        // 4. Partial receive (received < ordered)
        if (qtyReceived.compareTo(qtyOrdered) < 0) return "PARTIAL_RECEIVE";
        // 5. Partial invoice (received >= ordered but invoiced < ordered)
        if (qtyInvoiced.compareTo(qtyOrdered) < 0) return "PARTIAL_INVOICE";
        // 6. Stock mismatch (received ok + invoiced ok, but stock < received)
        if (qtyInStock.compareTo(qtyReceived) < 0) return "QTY_MISMATCH";
        // 7. All aligned
        return "MATCHED";
    }

    // ══════════════════════════════════════════════════════════════
    //  MATERIAL WARNINGS (Part 4.2 — shared by PaymentFacade + CashService)
    // ══════════════════════════════════════════════════════════════

    /**
     * Compute material-proof warnings for a BC. Never throws.
     * Returns French advisory strings for each non-MATCHED BC line.
     * If matchForBc fails → empty list + log (caller never sees the error).
     */
    public java.util.List<String> computeMaterialWarnings(Authentication auth, UUID bcId) {
        if (bcId == null) return java.util.List.of();
        java.util.List<String> warnings = new java.util.ArrayList<>();
        try {
            var matchRows = matchForBc(auth, bcId);
            for (var row : matchRows) {
                String status = row.status();
                if ("MATCHED".equals(status)) continue;
                String itemName = row.itemName() != null ? row.itemName() : "article";
                String msg = switch (status) {
                    case "MISSING_BL" -> "Ligne « " + itemName + " » : aucune réception (BL) enregistrée.";
                    case "MISSING_FACTURE" -> "Ligne « " + itemName + " » : reçu sans facture validée.";
                    case "OVER_INVOICE" -> "Ligne « " + itemName + " » : facturation supérieure à la commande.";
                    case "PARTIAL_RECEIVE" -> "Ligne « " + itemName + " » : réception partielle ("
                            + row.qtyReceived() + "/" + row.qtyOrdered() + ").";
                    case "PARTIAL_INVOICE" -> "Ligne « " + itemName + " » : facturation partielle ("
                            + row.qtyInvoiced() + "/" + row.qtyOrdered() + ").";
                    case "QTY_MISMATCH" -> "Ligne « " + itemName + " » : écart stock ("
                            + row.qtyInStockMoves() + "/" + row.qtyReceived() + ").";
                    default -> "Ligne « " + itemName + " » : statut de rapprochement non conforme (" + status + ").";
                };
                warnings.add(msg);
            }
        } catch (Exception e) {
            System.err.println("[PurchaseOrderService] computeMaterialWarnings failed (bcId="
                    + bcId + "): " + e.getMessage());
        }
        return warnings;
    }

    // ══════════════════════════════════════════════════════════════
    //  HELPERS (copied verbatim from StockService)
    // ══════════════════════════════════════════════════════════════

    private AppUser currentUser(Authentication auth) {
        return users.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }

    private boolean hasPermission(Authentication auth, String perm) {
        String authority = "PERM_" + perm;
        return auth.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .anyMatch(authority::equals);
    }

    private void requirePermission(Authentication auth, String perm, String action) {
        boolean owner = !auth.getAuthorities().isEmpty() && Boolean.TRUE.equals(currentUser(auth).getIsOwner());
        if (!owner && !hasPermission(auth, perm)) {
            throw new BusinessRuleException("FORBIDDEN",
                    "Permission manquante: PERM_" + perm + " — action: " + action);
        }
    }

    private boolean isProjectMember(UUID userId, UUID projectId) {
        Integer cnt = jdbc.queryForObject(
                "select case when hydra_sees_project_any(?, ?, 'PURCHASE_READ', 'STOCK_MOVE') then 1 else 0 end",
                Integer.class, projectId, userId);
        return cnt != null && cnt > 0;
    }

    private void requireProjectVisible(AppUser me, UUID projectId) {
        if (Boolean.TRUE.equals(me.getIsOwner())) return;
        if (!isProjectMember(me.getId(), projectId)) {
            throw new BusinessRuleException("FORBIDDEN", "Projet inaccessible");
        }
    }

    private void assertDraft(PurchaseOrder po) {
        if (po.getStatus() != PurchaseOrderStatus.DRAFT) {
            throw new BusinessRuleException("BC_NOT_DRAFT",
                    "Action impossible : le bon de commande n'est plus en brouillon (statut: "
                            + po.getStatus() + ")");
        }
    }

    private PurchaseOrder poOrNotFound(UUID orgId, UUID bcId) {
        return pos.findByIdAndOrgId(bcId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("BC_NOT_FOUND",
                        "Bon de commande introuvable"));
    }

    private PurchaseOrderLine lineOrNotFound(UUID orgId, UUID lineId) {
        return lines.findByIdAndOrgId(lineId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("BC_LINE_NOT_FOUND",
                        "Ligne de bon de commande introuvable"));
    }

    private String validateSupplier(UUID supplierPartyId, UUID orgId) {
        // Org-scoped party lookup (party is org-wide, not project-scoped — V20)
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select name from party where id = ? and org_id = ? and active = true",
                supplierPartyId, orgId);
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("BC_SUPPLIER_NOT_FOUND",
                    "Fournisseur introuvable dans cette organisation");
        }
        return (String) rows.get(0).get("name");
    }

    /** Document must exist in org and belong to a project the caller can access. */
    private void assertDocumentAccessible(AppUser me, UUID documentId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select d.id, f.project_id
                from document d
                join doc_folder f on f.id = d.folder_id
                where d.id = ? and d.org_id = ? and d.deleted_at is null
                """, documentId, me.getOrgId());
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("DOCUMENT_NOT_FOUND",
                    "Document introuvable dans cette organisation");
        }
        UUID docProject = (UUID) rows.get(0).get("project_id");
        if (!Boolean.TRUE.equals(me.getIsOwner()) && !isProjectMember(me.getId(), docProject)) {
            throw new BusinessRuleException("DOCUMENT_ACCESS_DENIED",
                    "Document rattaché à un projet inaccessible");
        }
    }

    private String projectName(UUID projectId) {
        try {
            return jdbc.queryForObject(
                    "select name from project where id = ?", String.class, projectId);
        } catch (Exception e) {
            return null;
        }
    }

    private String supplierName(PurchaseOrder po) {
        if (po.getSupplierPartyId() == null) return null;
        try {
            return jdbc.queryForObject(
                    "select name from party where id = ? and org_id = ?",
                    String.class, po.getSupplierPartyId(), po.getOrgId());
        } catch (Exception e) {
            return null;
        }
    }

    private List<BcLineResponse> loadLines(PurchaseOrder po) {
        return lines.findByPurchaseOrderIdAndOrgIdOrderByCreatedAt(po.getId(), po.getOrgId())
                .stream().map(this::toLineResponse).toList();
    }

    private BcLineResponse toLineResponse(PurchaseOrderLine l) {
        String itemName = null;
        Optional<StockItem> item = items.findByIdAndOrgId(l.getItemId(), l.getOrgId());
        if (item.isPresent()) itemName = item.get().getName();
        return new BcLineResponse(l.getId(), l.getPurchaseOrderId(), l.getItemId(), itemName,
                l.getQtyOrdered(), l.getUom(), l.getUnitPrice(), l.getNotes(),
                l.getCreatedBy(), l.getCreatedAt());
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
        String uom = req.uom() != null && !req.uom().isBlank() ? req.uom() : item.getUom();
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

    private BcResponse toBcResponse(PurchaseOrder po, String projectName, String supplierName,
                                     List<BcLineResponse> lineList, int lineCountHint) {
        int lineCount = lineCountHint > 0 ? lineCountHint : lineList.size();
        UUID replacedBy = replacedBy(po);
        return new BcResponse(po.getId(), po.getOrgId(), po.getProjectId(), projectName,
                po.getSupplierPartyId(), supplierName,
                po.getStatus().name(), po.getReference(), po.getOrderedAt(),
                po.getExpectedAt(), po.getNotes(), po.getDocumentId(),
                po.getCreatedBy(), po.getCreatedAt(), po.getUpdatedAt(),
                lineCount, lineList,
                po.getNumber(), po.getReplacesId(), numberOf(po.getReplacesId(), po.getOrgId()),
                replacedBy, replacedBy == null ? null : numberOf(replacedBy, po.getOrgId()),
                po.getStatus() == PurchaseOrderStatus.PENDING_APPROVAL ? approval.cumulative(po) : null);
    }

    /** F8: the number (or, for a draft, the typed reference) of a BC, for the correction links. */
    private String numberOf(UUID bcId, UUID orgId) {
        if (bcId == null) return null;
        List<String> r = jdbc.queryForList(
                "select coalesce(number, reference, 'Brouillon') from purchase_order where id = ? and org_id = ?",
                String.class, bcId, orgId);
        return r.isEmpty() ? null : r.get(0);
    }

    /** F8: the newest BC that corrects this one, or null. */
    private UUID replacedBy(PurchaseOrder po) {
        if (po.getId() == null) return null;
        List<UUID> r = jdbc.queryForList(
                "select id from purchase_order where replaces_id = ? and org_id = ? order by created_at desc limit 1",
                UUID.class, po.getId(), po.getOrgId());
        return r.isEmpty() ? null : r.get(0);
    }

    /** F8 (BR-X-16): a closed month refuses a BC dated in it — same rule as the database trigger. */
    private void requireMonthOpen(UUID orgId, UUID projectId, LocalDate day) {
        Boolean closed = jdbc.queryForObject("select hydra_month_closed(?, ?, ?)", Boolean.class, orgId, projectId, day);
        if (Boolean.TRUE.equals(closed)) {
            throw new BusinessRuleException("PERIOD_CLOSED", "Le mois de "
                    + tn.hydra.period.PeriodCloseService.monthLabel(day)
                    + " est clôturé : choisissez une date dans un mois ouvert.");
        }
    }

    private PurchaseOrderStatus parseStatus(String s) {
        if (s == null || s.isBlank()) return null;
        try {
            return PurchaseOrderStatus.valueOf(s.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("INVALID_STATUS",
                    "Statut invalide: " + s + " (valeurs: DRAFT, CONFIRMED, CANCELLED, CLOSED)");
        }
    }

    private static java.time.Instant toInstant(Object o) {
        if (o == null) return null;
        if (o instanceof java.time.Instant i) return i;
        if (o instanceof java.sql.Timestamp ts) return ts.toInstant();
        if (o instanceof java.time.OffsetDateTime odt) return odt.toInstant();
        if (o instanceof java.time.LocalDateTime ldt) return ldt.toInstant(java.time.ZoneOffset.UTC);
        return java.time.Instant.parse(o.toString());
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String jsonOrNull(String s) {
        return s == null ? "null" : "\"" + esc(s) + "\"";
    }
}
