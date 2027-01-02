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
import tn.hydra.purchase.match.InvoiceMatch;
import tn.hydra.purchase.tax.InvoiceTaxes;
import tn.hydra.subcontract.SubInvoices;
import tn.hydra.purchase.domain.BonLivraison;
import tn.hydra.purchase.domain.Facture;
import tn.hydra.purchase.domain.FactureLine;
import tn.hydra.purchase.domain.FactureStatus;
import tn.hydra.purchase.domain.PurchaseOrder;
import tn.hydra.purchase.domain.PurchaseOrderStatus;
import tn.hydra.purchase.repository.BonLivraisonRepository;
import tn.hydra.purchase.repository.FactureLineRepository;
import tn.hydra.purchase.repository.FactureRepository;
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
 *  FactureService — Facture (supplier invoice) lifecycle.
 * ============================================================================
 *
 *  Mirrors PurchaseOrderService / BonLivraisonService conventions:
 *    - DTOs as static nested records.
 *    - Two-layer security: @PreAuthorize (HTTP) + requirePermission +
 *      requireProjectVisible (service, IDOR-safe).
 *    - Hand-rolled JSON audit (esc / jsonOrNull helpers).
 *
 *  Rules (Part 3.1):
 *    DRAFT → validate() → VALIDATED (requires ≥1 line; lines frozen)
 *    DRAFT → cancel() → CANCELLED
 *    VALIDATED → cancel() → CANCELLED (reason stored in audit)
 *    Free facture (bc_id + bl_id null) allowed.
 *    Supplier mismatch (facture vs BC, both set) → 409 FACTURE_SUPPLIER_MISMATCH.
 *    BL/BC mismatch (BL's bc_id ≠ facture's bc_id, both set) → 409 FACTURE_BL_BC_MISMATCH.
 * ============================================================================
 */
@Service
public class FactureService {

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final EventLogService audit;
    private final FactureRepository factures;
    private final FactureLineRepository facLines;
    private final PurchaseOrderRepository pos;
    private final BonLivraisonRepository bls;
    private final StockItemRepository items;

    private final DomainEventService domainEvents;
    private final FactureRules rules;
    private final FactureQuery query;
    private final InvoiceMatch match;
    private final InvoiceTaxes taxes;
    private final SubInvoices forWork;
    private final OrderPrices prices;

    private final FolderAccessService folders;

    public FactureService(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit,
                          FactureRepository factures, FactureLineRepository facLines,
                          PurchaseOrderRepository pos, BonLivraisonRepository bls,
                          StockItemRepository items,
            DomainEventService domainEvents, FactureRules rules, FactureQuery query, InvoiceMatch match, InvoiceTaxes taxes, SubInvoices forWork, OrderPrices prices, FolderAccessService folders) {
        this.folders = folders;
        this.prices = prices;
        this.forWork = forWork;
        this.taxes = taxes;
        this.match = match;
        this.rules = rules;
        this.query = query;
        this.domainEvents = domainEvents;
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
        this.factures = factures;
        this.facLines = facLines;
        this.pos = pos;
        this.bls = bls;
        this.items = items;
    }

    // ══════════════════════════════════════════════════════════════
    //  DTOs
    // ══════════════════════════════════════════════════════════════

    public record FactureLineResponse(UUID id, UUID factureId, UUID itemId, String itemName,
                                       UUID bcLineId, UUID blLineId, String description,
                                       BigDecimal qty, String uom, BigDecimal unitPrice, BigDecimal lineHt,
                                       String notes, UUID createdBy, Instant createdAt) {}

    public record FactureResponse(UUID id, UUID orgId, UUID projectId, String projectName,
                                   UUID supplierPartyId, String supplierName,
                                   UUID bcId, String bcReference, UUID blId, String blReference,
                                   String status, String reference, LocalDate invoiceDate, LocalDate dueDate,
                                   BigDecimal amountHt, BigDecimal amountTva, BigDecimal amountTtc,
                                   UUID documentId, String notes,
                                   UUID createdBy, Instant createdAt, Instant updatedAt,
                                   Integer lineCount, List<FactureLineResponse> lines,
                                   BigDecimal withheldAmount, FactureQuery.Balance balance,
                                   List<FactureQuery.Payment> payments, List<InvoiceTaxes.Line> taxes,
                                   UUID creditOf, String creditOfReference, List<FactureQuery.Credit> credits,
                                   FactureQuery.Version corrects, FactureQuery.Version correctedBy) {}

    public record CreateFactureLineRequest(UUID itemId, UUID bcLineId, UUID blLineId,
                                            String description, BigDecimal qty, String uom,
                                            BigDecimal unitPrice, BigDecimal lineHt, String notes) {}

    public record CreateFactureRequest(UUID projectId, UUID supplierPartyId, UUID bcId, UUID blId,
                                        String reference, LocalDate invoiceDate, LocalDate dueDate,
                                        BigDecimal amountHt, BigDecimal amountTva, BigDecimal amountTtc,
                                        UUID documentId, String notes,
                                        List<CreateFactureLineRequest> lines, BigDecimal withheldAmount, List<InvoiceTaxes.Asked> taxes,
                                        SubInvoices.Answer sub) {
        @com.fasterxml.jackson.annotation.JsonCreator
        public CreateFactureRequest {}

        /** Without the detail of the taxes (before T93). */
        public CreateFactureRequest(UUID projectId, UUID supplierPartyId, UUID bcId, UUID blId, String reference,
                                    LocalDate invoiceDate, LocalDate dueDate, BigDecimal amountHt, BigDecimal amountTva,
                                    BigDecimal amountTtc, UUID documentId, String notes,
                                    List<CreateFactureLineRequest> lines, BigDecimal withheldAmount) {
            this(projectId, supplierPartyId, bcId, blId, reference, invoiceDate, dueDate, amountHt, amountTva,
                    amountTtc, documentId, notes, lines, withheldAmount, null, null);
        }

        /** Before V1.3 (no withheld amount). */
        public CreateFactureRequest(UUID projectId, UUID supplierPartyId, UUID bcId, UUID blId, String reference,
                                    LocalDate invoiceDate, LocalDate dueDate, BigDecimal amountHt, BigDecimal amountTva,
                                    BigDecimal amountTtc, UUID documentId, String notes,
                                    List<CreateFactureLineRequest> lines) {
            this(projectId, supplierPartyId, bcId, blId, reference, invoiceDate, dueDate, amountHt, amountTva,
                    amountTtc, documentId, notes, lines, null);
        }
    }

    public record UpdateFactureRequest(String reference, UUID supplierPartyId, LocalDate invoiceDate,
                                        LocalDate dueDate, BigDecimal amountHt, BigDecimal amountTva,
                                        BigDecimal amountTtc, UUID documentId, String notes,
                                        BigDecimal withheldAmount, List<InvoiceTaxes.Asked> taxes) {}

    public record UpdateFactureLineRequest(BigDecimal qty, String uom, BigDecimal unitPrice,
                                            BigDecimal lineHt, String notes) {}

    public record CancelRequest(String reason) {}

    public record LinkDocumentRequest(UUID documentId) {}

    // ══════════════════════════════════════════════════════════════
    //  CREATE
    // ══════════════════════════════════════════════════════════════

    @Transactional
    public FactureResponse create(Authentication auth, CreateFactureRequest req) { return create(auth, req, null, null); }

    /** corrects: the invoice that this one replaces (InvoiceCorrection, T459), which is cancelled in the same act. */
    @Transactional
    public FactureResponse create(Authentication auth, CreateFactureRequest req, UUID corrects, String why) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "INVOICE_WRITE", "create-facture");
        if (req.projectId() == null) throw new BadRequestException("PROJECT_REQUIRED", "projectId est requis");
        requireProjectVisible(me, req.projectId());

        // Validate BC (if set) — same project
        String bcReference = null;
        UUID bcSupplier = null;
        if (req.bcId() != null) {
            PurchaseOrder po = pos.findByIdAndOrgId(req.bcId(), me.getOrgId())
                    .orElseThrow(() -> new ResourceNotFoundException("BC_NOT_FOUND", "Bon de commande introuvable"));
            if (!po.getProjectId().equals(req.projectId())) {
                throw new BusinessRuleException("FACTURE_PROJECT_MISMATCH",
                        "Le bon de commande n'appartient pas à ce projet");
            }
            bcReference = po.getReference();
            bcSupplier = po.getSupplierPartyId();
        }

        // Validate BL (if set) — same project + if BC also set, BL must reference same BC
        String blReference = null;
        if (req.blId() != null) {
            BonLivraison bl = bls.findByIdAndOrgId(req.blId(), me.getOrgId())
                    .orElseThrow(() -> new ResourceNotFoundException("BL_NOT_FOUND", "Bon de livraison introuvable"));
            if (!bl.getProjectId().equals(req.projectId())) {
                throw new BusinessRuleException("FACTURE_PROJECT_MISMATCH",
                        "Le bon de livraison n'appartient pas à ce projet");
            }
            blReference = bl.getReference();
            // If BC also set, BL must reference the same BC
            if (req.bcId() != null && bl.getBcId() != null && !bl.getBcId().equals(req.bcId())) {
                throw new BusinessRuleException("FACTURE_BL_BC_MISMATCH",
                        "Le bon de livraison ne référence pas le même bon de commande");
            }
        }

        rules.checkSupplier(me.getOrgId(), req.bcId(), req.supplierPartyId());

        // Validate supplier (org-scoped party); V1.3: the BC gives it when the form does not
        UUID supplierId = req.supplierPartyId() != null ? req.supplierPartyId() : bcSupplier;
        String supplierName = null;
        if (supplierId != null) {
            supplierName = validateSupplier(supplierId, me.getOrgId());
        }

        // Validate document access (if provided)
        if (req.documentId() != null) {
            assertDocumentAccessible(me, req.documentId());
        }

        Instant now = Instant.now();
        Facture f = new Facture();
        f.markNew();
        f.setOrgId(me.getOrgId());
        f.setProjectId(req.projectId());
        f.setSupplierPartyId(supplierId);
        f.setBcId(req.bcId());
        f.setBlId(req.blId());
        f.setStatus(FactureStatus.DRAFT);
        f.setReference(req.reference());
        f.setInvoiceDate(req.invoiceDate() != null ? req.invoiceDate() : LocalDate.now());
        f.setDueDate(req.dueDate());
        f.setAmountHt(req.amountHt());
        f.setAmountTva(req.amountTva());
        f.setAmountTtc(req.amountTtc());
        f.setWithheldAmount(withheld(req.withheldAmount()));
        f.setDocumentId(req.documentId());
        f.setNotes(req.notes());
        f.setCorrectsId(corrects);
        f.setCorrectReason(why);
        f.setCreatedBy(me.getId());
        f.setCreatedAt(now);
        f.setUpdatedAt(now);
        List<InvoiceTaxes.Line> detail = taxes.prepare(f, req.taxes(), req.amountTtc());   // T93: TVA and TTC are the sums of the taxes
        rules.refuseDuplicate(f.getOrgId(), corrects == null ? f.getId() : corrects, f.getSupplierPartyId(), f.getReference(), f.getInvoiceDate());
        factures.saveAndFlush(f);
        taxes.store(f, detail, me.getId());
        if (req.sub() != null) forWork.answer(me, f.getId(), req.sub());   // T155: « Pour quelle situation ? »

        List<FactureLineResponse> lineResps = new ArrayList<>();
        if (req.lines() != null) {
            for (CreateFactureLineRequest lineReq : req.lines()) {
                lineResps.add(createLineInternal(f, lineReq, me, now));
            }
        }

        audit.log("STOCK_FACTURE_CREATED", "facture", f.getId(),
                "{\"projectId\":\"" + f.getProjectId() + "\""
                + ",\"reference\":" + jsonOrNull(f.getReference())
                + ",\"bcId\":" + (f.getBcId() == null ? "null" : "\"" + f.getBcId() + "\"")
                + ",\"blId\":" + (f.getBlId() == null ? "null" : "\"" + f.getBlId() + "\"")
                + ",\"lineCount\":" + lineResps.size()
                + "}");

        domainEvents.publish(f.getOrgId(), EventType.INVOICE_RECORDED, "facture", f.getId(), f.getProjectId(),
                DomainEventService.payload("factureId", f.getId(), "purchaseOrderId", f.getBcId(),
                        "bonLivraisonId", f.getBlId(), "amountHt", f.getAmountHt(),
                        "amountTva", f.getAmountTva(), "amountTtc", f.getAmountTtc(), "lineCount", lineResps.size()));

        return toFactureResponse(f, projectName(f.getProjectId()), bcReference, blReference,
                supplierName, lineResps, lineResps.size());
    }

    // ══════════════════════════════════════════════════════════════
    //  LIST
    // ══════════════════════════════════════════════════════════════

    public FactureQuery.FacturePage list(Authentication auth, FactureQuery.Filter filter, int page, int size) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "INVOICE_READ", "list-facture");
        if (filter.projectId() != null) requireProjectVisible(me, filter.projectId());
        return query.list(me, "INVOICE_READ", filter, page, size);
    }

    public byte[] export(Authentication auth, FactureQuery.Filter filter) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "INVOICE_READ", "export-facture");
        return query.export(me, "INVOICE_READ", filter);
    }

    // ══════════════════════════════════════════════════════════════
    //  DETAIL
    // ══════════════════════════════════════════════════════════════

    public FactureResponse detail(Authentication auth, UUID factureId) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "INVOICE_READ", "facture-detail");
        Facture f = factureOrNotFound(me.getOrgId(), factureId);
        requireProjectVisible(me, f.getProjectId());
        return toFactureResponse(f, projectName(f.getProjectId()),
                bcReference(f.getBcId(), me.getOrgId()), blReference(f.getBlId(), me.getOrgId()),
                supplierName(f), loadLines(f), 0);
    }

    // ══════════════════════════════════════════════════════════════
    //  PATCH (DRAFT only)
    // ══════════════════════════════════════════════════════════════

    @Transactional
    public FactureResponse update(Authentication auth, UUID factureId, UpdateFactureRequest req) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "INVOICE_WRITE", "update-facture");
        Facture f = factureOrNotFound(me.getOrgId(), factureId);
        requireProjectVisible(me, f.getProjectId());
        assertDraft(f);

        if (req.reference() != null) f.setReference(req.reference().isBlank() ? null : req.reference());
        if (req.supplierPartyId() != null) {
            validateSupplier(req.supplierPartyId(), me.getOrgId());
            rules.checkSupplier(me.getOrgId(), f.getBcId(), req.supplierPartyId());
            if (!req.supplierPartyId().equals(f.getSupplierPartyId())) forWork.forget(me.getOrgId(), factureId);
            f.setSupplierPartyId(req.supplierPartyId());
        }
        if (req.invoiceDate() != null) f.setInvoiceDate(req.invoiceDate());
        f.setDueDate(req.dueDate()); // nullable
        if (req.amountHt() != null) f.setAmountHt(req.amountHt());
        if (req.amountTva() != null) f.setAmountTva(req.amountTva());
        if (req.amountTtc() != null) f.setAmountTtc(req.amountTtc());
        if (req.withheldAmount() != null) f.setWithheldAmount(withheld(req.withheldAmount()));
        if (req.notes() != null) f.setNotes(req.notes().isBlank() ? null : req.notes());
        if (req.documentId() != null) {
            assertDocumentAccessible(me, req.documentId());
            f.setDocumentId(req.documentId());
        }
        f.setUpdatedAt(Instant.now());
        List<InvoiceTaxes.Line> detail = taxes.prepare(f, req.taxes(), req.amountTtc());   // T93: TVA and TTC are the sums of the taxes
        rules.refuseDuplicate(f.getOrgId(), f.getId(), f.getSupplierPartyId(), f.getReference(), f.getInvoiceDate());
        factures.saveAndFlush(f);
        taxes.store(f, detail, me.getId());

        audit.log("STOCK_FACTURE_UPDATED", "facture", f.getId(),
                "{\"reference\":" + jsonOrNull(f.getReference()) + "}");

        return toFactureResponse(f, projectName(f.getProjectId()),
                bcReference(f.getBcId(), me.getOrgId()), blReference(f.getBlId(), me.getOrgId()),
                supplierName(f), loadLines(f), 0);
    }

    // ══════════════════════════════════════════════════════════════
    //  LINE CRUD (DRAFT only)
    // ══════════════════════════════════════════════════════════════

    @Transactional
    public FactureLineResponse addLine(Authentication auth, UUID factureId, CreateFactureLineRequest req) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "INVOICE_WRITE", "add-facture-line");
        Facture f = factureOrNotFound(me.getOrgId(), factureId);
        requireProjectVisible(me, f.getProjectId());
        assertDraft(f);
        if (req.description() == null || req.description().isBlank()) {
            throw new BadRequestException("FACTURE_LINE_DESC_REQUIRED", "description est requise");
        }
        if (req.qty() == null || req.qty().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("FACTURE_LINE_QTY_INVALID", "qty doit être > 0");
        }
        return createLineInternal(f, req, me, Instant.now());
    }

    @Transactional
    public FactureLineResponse updateLine(Authentication auth, UUID factureId, UUID lineId, UpdateFactureLineRequest req) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "INVOICE_WRITE", "update-facture-line");
        Facture f = factureOrNotFound(me.getOrgId(), factureId);
        requireProjectVisible(me, f.getProjectId());
        assertDraft(f);
        FactureLine line = lineOrNotFound(me.getOrgId(), lineId);
        if (!line.getFactureId().equals(factureId)) {
            throw new BusinessRuleException("FACTURE_LINE_MISMATCH", "La ligne n'appartient pas à cette facture");
        }
        if (req.qty() != null) {
            if (req.qty().compareTo(BigDecimal.ZERO) <= 0) {
                throw new BadRequestException("FACTURE_LINE_QTY_INVALID", "qty doit être > 0");
            }
            line.setQty(req.qty());
        }
        if (req.uom() != null) line.setUom(req.uom().isBlank() ? null : req.uom());
        if (req.unitPrice() != null) line.setUnitPrice(req.unitPrice());
        if (req.lineHt() != null) line.setLineHt(req.lineHt());
        if (req.notes() != null) line.setNotes(req.notes().isBlank() ? null : req.notes());
        line.setUpdatedAt(Instant.now());
        facLines.save(line);
        audit.log("STOCK_FACTURE_LINE_UPDATED", "facture_line", line.getId(),
                "{\"qty\":" + line.getQty() + "}");
        return toLineResponse(line);
    }

    @Transactional
    public void removeLine(Authentication auth, UUID factureId, UUID lineId) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "INVOICE_WRITE", "remove-facture-line");
        Facture f = factureOrNotFound(me.getOrgId(), factureId);
        requireProjectVisible(me, f.getProjectId());
        assertDraft(f);
        FactureLine line = lineOrNotFound(me.getOrgId(), lineId);
        if (!line.getFactureId().equals(factureId)) {
            throw new BusinessRuleException("FACTURE_LINE_MISMATCH", "La ligne n'appartient pas à cette facture");
        }
        facLines.delete(line);
        audit.log("STOCK_FACTURE_LINE_REMOVED", "facture_line", line.getId(),
                "{\"factureId\":\"" + f.getId() + "\"}");
    }

    // ══════════════════════════════════════════════════════════════
    //  VALIDATE / CANCEL
    // ══════════════════════════════════════════════════════════════

    @Transactional
    public FactureResponse validate(Authentication auth, UUID factureId) { return validate(auth, factureId, null); }

    /** After {@link OrderPrices.ToApprove}: asked in its own transaction, the invoice stays a draft. */
    public void askPrice(Authentication auth, OrderPrices.ToApprove price) { prices.ask(auth, currentUser(auth), price.order(), price.amount()); }

    /** reason: asked when the invoice does not agree with the delivery or the order (InvoiceMatch). */
    @Transactional
    public FactureResponse validate(Authentication auth, UUID factureId, String reason) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "INVOICE_WRITE", "validate-facture");
        Facture f = factureOrNotFound(me.getOrgId(), factureId);
        requireProjectVisible(me, f.getProjectId());
        assertDraft(f);
        long lineCount = facLines.countByFactureIdAndOrgId(factureId, me.getOrgId());
        if (lineCount == 0) {
            throw new BusinessRuleException("FACTURE_NO_LINES",
                    "Impossible de valider une facture sans lignes");
        }
        rules.checkComplete(f);
        rules.refuseDuplicate(f.getOrgId(), f.getId(), f.getSupplierPartyId(), f.getReference(), f.getInvoiceDate());
        forWork.accept(me, factureId, reason);       // T155: joined to an attachement, or « Autre chose »
        match.accept(auth, me, factureId, reason);   // T23: not more than received, not dearer than ordered
        f.setStatus(FactureStatus.VALIDATED);
        f.setUpdatedAt(Instant.now());
        factures.saveAndFlush(f);
        prices.accept(me, factureId);                // D354: what the order really costs is approved
        audit.log("STOCK_FACTURE_VALIDATED", "facture", f.getId(),
                "{\"lineCount\":" + lineCount + "}");
        return toFactureResponse(f, projectName(f.getProjectId()),
                bcReference(f.getBcId(), me.getOrgId()), blReference(f.getBlId(), me.getOrgId()),
                supplierName(f), loadLines(f), (int) lineCount);
    }

    @Transactional
    public FactureResponse cancel(Authentication auth, UUID factureId, CancelRequest req) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "INVOICE_WRITE", "cancel-facture");
        Facture f = factureOrNotFound(me.getOrgId(), factureId);
        requireProjectVisible(me, f.getProjectId());
        // Cancel allowed from DRAFT or VALIDATED
        if (f.getStatus() != FactureStatus.DRAFT && f.getStatus() != FactureStatus.VALIDATED) {
            throw new BusinessRuleException("FACTURE_INVALID_STATUS",
                    "Annulation impossible depuis le statut " + f.getStatus());
        }
        String reason = req != null && req.reason() != null ? req.reason().trim() : null;
        String previousStatus = f.getStatus().name();
        rules.refuseCancelIfPaid(me.getOrgId(), factureId);
        f.setStatus(FactureStatus.CANCELLED);
        f.setUpdatedAt(Instant.now());
        factures.saveAndFlush(f);
        audit.log("STOCK_FACTURE_CANCELLED", "facture", f.getId(),
                "{\"previousStatus\":\"" + previousStatus + "\""
                + ",\"reason\":" + jsonOrNull(reason) + "}");
        return toFactureResponse(f, projectName(f.getProjectId()),
                bcReference(f.getBcId(), me.getOrgId()), blReference(f.getBlId(), me.getOrgId()),
                supplierName(f), loadLines(f), 0);
    }

    // ══════════════════════════════════════════════════════════════
    //  DOCUMENT LINK
    // ══════════════════════════════════════════════════════════════

    @Transactional
    public Map<String, Object> linkDocument(Authentication auth, UUID factureId, LinkDocumentRequest req) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "INVOICE_WRITE", "link-facture-document");
        Facture f = factureOrNotFound(me.getOrgId(), factureId);
        requireProjectVisible(me, f.getProjectId());
        if (req.documentId() == null) {
            throw new BadRequestException("DOCUMENT_REQUIRED", "documentId est requis");
        }
        assertDocumentAccessible(me, req.documentId());
        if (f.getDocumentId() != null && !f.getDocumentId().equals(req.documentId())) {
            throw new BusinessRuleException("FACTURE_DOCUMENT_ALREADY_LINKED",
                    "Cette facture a déjà un document principal. Utilisez PATCH pour le changer.");
        }
        f.setDocumentId(req.documentId());
        f.setUpdatedAt(Instant.now());
        factures.save(f);
        audit.log("STOCK_FACTURE_DOCUMENT_LINKED", "facture", f.getId(),
                "{\"documentId\":\"" + req.documentId() + "\"}");
        return Map.of("linked", true, "documentId", req.documentId());
    }

    // ══════════════════════════════════════════════════════════════
    //  HELPERS (copied verbatim from PurchaseOrderService)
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
                "select case when hydra_sees_project(?, ?, 'INVOICE_READ') then 1 else 0 end",
                Integer.class, projectId, userId);
        return cnt != null && cnt > 0;
    }

    private void requireProjectVisible(AppUser me, UUID projectId) {
        if (Boolean.TRUE.equals(me.getIsOwner())) return;
        if (!isProjectMember(me.getId(), projectId)) {
            throw new BusinessRuleException("FORBIDDEN", "Projet inaccessible");
        }
    }

    private void assertDraft(Facture f) {
        if (f.getStatus() != FactureStatus.DRAFT) {
            throw new BusinessRuleException("FACTURE_NOT_DRAFT",
                    "Action impossible : la facture n'est plus en brouillon (statut: "
                            + f.getStatus() + ")");
        }
    }

    private Facture factureOrNotFound(UUID orgId, UUID factureId) {
        return factures.findByIdAndOrgId(factureId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("FACTURE_NOT_FOUND",
                        "Facture introuvable"));
    }

    private FactureLine lineOrNotFound(UUID orgId, UUID lineId) {
        return facLines.findByIdAndOrgId(lineId, orgId)
                .orElseThrow(() -> new ResourceNotFoundException("FACTURE_LINE_NOT_FOUND",
                        "Ligne de facture introuvable"));
    }

    private String validateSupplier(UUID supplierPartyId, UUID orgId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select name from party where id = ? and org_id = ? and active = true",
                supplierPartyId, orgId);
        if (rows.isEmpty()) {
            throw new ResourceNotFoundException("BC_SUPPLIER_NOT_FOUND",
                    "Fournisseur introuvable dans cette organisation");
        }
        return (String) rows.get(0).get("name");
    }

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
        folders.assertMayTie(me.getId(), documentId);
    }

    private String projectName(UUID projectId) {
        try { return jdbc.queryForObject("select name from project where id = ?", String.class, projectId); }
        catch (Exception e) { return null; }
    }

    private String bcReference(UUID bcId, UUID orgId) {
        if (bcId == null) return null;
        try { return jdbc.queryForObject("select reference from purchase_order where id = ? and org_id = ?",
                String.class, bcId, orgId); }
        catch (Exception e) { return null; }
    }

    private String blReference(UUID blId, UUID orgId) {
        if (blId == null) return null;
        try { return jdbc.queryForObject("select reference from bon_livraison where id = ? and org_id = ?",
                String.class, blId, orgId); }
        catch (Exception e) { return null; }
    }

    private String supplierName(Facture f) {
        if (f.getSupplierPartyId() == null) return null;
        try { return jdbc.queryForObject("select name from party where id = ? and org_id = ?",
                String.class, f.getSupplierPartyId(), f.getOrgId()); }
        catch (Exception e) { return null; }
    }

    private List<FactureLineResponse> loadLines(Facture f) {
        return facLines.findByFactureIdAndOrgIdOrderByCreatedAt(f.getId(), f.getOrgId())
                .stream().map(this::toLineResponse).toList();
    }

    private FactureLineResponse toLineResponse(FactureLine l) {
        String itemName = null;
        if (l.getItemId() != null) {
            Optional<StockItem> item = items.findByIdAndOrgId(l.getItemId(), l.getOrgId());
            if (item.isPresent()) itemName = item.get().getName();
        }
        return new FactureLineResponse(l.getId(), l.getFactureId(), l.getItemId(), itemName,
                l.getBcLineId(), l.getBlLineId(), l.getDescription(),
                l.getQty(), l.getUom(), l.getUnitPrice(), l.getLineHt(),
                l.getNotes(), l.getCreatedBy(), l.getCreatedAt());
    }

    private FactureLineResponse createLineInternal(Facture f, CreateFactureLineRequest req, AppUser me, Instant now) {
        if (req.qty() == null || req.qty().compareTo(BigDecimal.ZERO) <= 0) {
            throw new BadRequestException("FACTURE_LINE_QTY_INVALID", "qty doit être > 0");
        }
        if (req.description() == null || req.description().isBlank()) {
            throw new BadRequestException("FACTURE_LINE_DESC_REQUIRED", "description est requise");
        }
        rules.checkLineOrigin(f, req.bcLineId(), req.blLineId());
        String itemName = null;
        if (req.itemId() != null) {
            StockItem item = items.findByIdAndOrgId(req.itemId(), f.getOrgId())
                    .orElseThrow(() -> new ResourceNotFoundException("BC_LINE_ITEM_NOT_FOUND",
                            "Article introuvable dans cette organisation"));
            itemName = item.getName();
        }
        FactureLine line = new FactureLine();
        line.markNew();
        line.setOrgId(f.getOrgId());
        line.setFactureId(f.getId());
        line.setItemId(req.itemId());
        line.setBcLineId(req.bcLineId());
        line.setBlLineId(req.blLineId());
        line.setDescription(req.description().trim());
        line.setQty(req.qty());
        line.setUom(req.uom());
        line.setUnitPrice(req.unitPrice());
        line.setLineHt(req.lineHt());
        line.setNotes(req.notes());
        line.setCreatedBy(me.getId());
        line.setCreatedAt(now);
        line.setUpdatedAt(now);
        facLines.save(line);
        return new FactureLineResponse(line.getId(), f.getId(), req.itemId(), itemName,
                req.bcLineId(), req.blLineId(), line.getDescription(),
                line.getQty(), req.uom(), req.unitPrice(), req.lineHt(),
                req.notes(), me.getId(), now);
    }

    private FactureResponse toFactureResponse(Facture f, String projectName, String bcReference,
                                                String blReference, String supplierName,
                                                List<FactureLineResponse> lineList, int lineCountHint) {
        int lineCount = lineCountHint > 0 ? lineCountHint : lineList.size();
        return new FactureResponse(f.getId(), f.getOrgId(), f.getProjectId(), projectName,
                f.getSupplierPartyId(), supplierName,
                f.getBcId(), bcReference, f.getBlId(), blReference,
                f.getStatus().name(), f.getReference(), f.getInvoiceDate(), f.getDueDate(),
                f.getAmountHt(), f.getAmountTva(), f.getAmountTtc(),
                f.getDocumentId(), f.getNotes(),
                f.getCreatedBy(), f.getCreatedAt(), f.getUpdatedAt(),
                lineCount, lineList,
                f.getWithheldAmount(), query.balance(f.getOrgId(), f.getId()), query.payments(f.getOrgId(), f.getId()),
                taxes.of(f.getOrgId(), f.getId()), f.getCreditOf(), f.getCreditOf() == null ? null : factureOrNotFound(f.getOrgId(), f.getCreditOf()).getReference(),
                query.credits(f.getOrgId(), f.getId()), query.version(f.getOrgId(), f.getId(), true), query.version(f.getOrgId(), f.getId(), false));
    }

    private static BigDecimal withheld(BigDecimal amount) {
        if (amount == null) return BigDecimal.ZERO;
        if (amount.signum() < 0) throw new BadRequestException("WITHHELD_INVALID", "La retenue ne peut pas être négative.");
        return amount;
    }

    private static String esc(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private static String jsonOrNull(String s) {
        return s == null ? "null" : "\"" + esc(s) + "\"";
    }
}
