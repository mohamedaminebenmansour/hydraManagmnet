package tn.hydra.cash.movement;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.CashService.CreateMovementRequest;
import tn.hydra.cash.CashService.MovementDetailResponse;
import tn.hydra.cash.CashService.MovementResponse;
import tn.hydra.cash.CashService.UpdateMovementRequest;
import tn.hydra.cash.payable.AllocationService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.dto.DocumentResponse;
import tn.hydra.document.service.DocumentService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static tn.hydra.cash.movement.CashText.blankToNull;
import static tn.hydra.cash.movement.CashText.jsonEscape;
import static tn.hydra.cash.movement.CashText.normalizeType;

/**
 * Creates and corrects a draft, attaches its document (T14). A validated movement is never changed here.
 */
@Service
public class MovementWriter {

    private final JdbcTemplate jdbc;
    private final EventLogService audit;
    private final DocumentService documentService;
    private final CashAccess cashAccess;
    private final MovementRows movementRows;
    private final AllocationService allocations;
    private final MovementInput movementInput;
    private final MovementReads movementReads;

    public MovementWriter(JdbcTemplate jdbc, EventLogService audit, DocumentService documentService, CashAccess cashAccess,
                          MovementRows movementRows, AllocationService allocations, MovementInput movementInput,
                          MovementReads movementReads) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.documentService = documentService;
        this.cashAccess = cashAccess;
        this.movementRows = movementRows;
        this.allocations = allocations;
        this.movementInput = movementInput;
        this.movementReads = movementReads;
    }

    /**
     * Create a DRAFT movement. Validates type/pots/amount/date + caller has write access.
     * Its approval is written by the circuit only ({@link MovementApproval#linkProcessInstance}), never received.
     */
    @Transactional
    public MovementResponse createMovement(Authentication auth, CreateMovementRequest req) {
        AppUser me = cashAccess.currentUser(auth);
        if (req.processInstanceId() != null) {
            throw new BusinessRuleException("APPROVAL_NOT_FROM_A_SCREEN", "Le numéro d'une validation ne se donne pas : envoyez le paiement, HYDRA demande la validation.");
        }

        // ── Claimed vs assessed normalization (TASK 1) ─────────────────
        // amount is the posting source of truth and stays in sync with
        // assessed_amount: the caisse always posts the ASSESSED amount.
        BigDecimal claimed = req.claimedAmount();
        BigDecimal assessed = req.assessedAmount();
        String varianceReason = blankToNull(req.varianceReason());
        if (claimed != null && assessed == null) {
            assessed = claimed;               // claimed only → no variance
        }
        BigDecimal effectiveAmount = assessed != null ? assessed : req.amount();

        movementInput.validateMovementInput(req.movementType(), effectiveAmount, req.movementDate(),
                req.fromPotId(), req.toPotId());
        movementInput.validateClaimedAssessed(claimed, assessed, varianceReason);
        // V26 enriched fields — normalize + validate enums (returns null for blank)
        String paymentMode = movementInput.validatePaymentMode(req.paymentMode());
        String nature      = movementInput.validateNature(req.nature());
        String paymentRef  = blankToNull(req.paymentRef());
        String voucherNo   = blankToNull(req.voucherNo());
        String invoiceRef  = blankToNull(req.invoiceRef());
        String moneyKind   = movementInput.validateMoneyKind(req.movementType(), req.moneyKind());

        UUID resolvedProjectId = req.projectId() != null ? req.projectId() : projectOfBoxes(req.fromPotId(), req.toPotId(), me);

        cashAccess.requireCanWrite(auth, me, resolvedProjectId, "create-movement");

        // Validate pot ownership (must be in caller's org)
        movementInput.validatePotInOrg(req.fromPotId(), me.getOrgId());
        movementInput.validatePotInOrg(req.toPotId(), me.getOrgId());
        cashAccess.requireUse(me, "CASH_DRAFT", resolvedProjectId, req.fromPotId(), req.toPotId());

        // Part 4.1 — IDOR validation for commercial links
        if (req.bcId() != null) {
            cashAccess.requireUse(me, "CASH_DRAFT", movementInput.validateCommercialLink(req.bcId(), me.getOrgId(), resolvedProjectId,
                    "purchase_order", "PAYMENT_BC_PROJECT_MISMATCH"));
        }
        if (req.factureId() != null) {
            cashAccess.requireUse(me, "CASH_DRAFT", movementInput.validateCommercialLink(req.factureId(), me.getOrgId(), resolvedProjectId,
                    "facture", "PAYMENT_FACTURE_PROJECT_MISMATCH"));
        }

        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into cash_movement
                  (id, org_id, movement_type, amount, currency, movement_date,
                   from_pot_id, to_pot_id, project_id, party_id, label, note,
                   claimed_amount, assessed_amount, variance_reason,
                   payment_mode, payment_ref, voucher_no, nature, invoice_ref,
                   bc_id, facture_id, money_kind,
                   status, created_by, created_at)
                values (?, ?, ?, ?, 'TND', ?, ?, ?, ?, ?, ?, ?,
                        ?, ?, ?,
                        ?, ?, ?, ?, ?,
                        ?, ?, ?,
                        'DRAFT', ?, now())
                """, id, me.getOrgId(), normalizeType(req.movementType()), effectiveAmount,
                Date.valueOf(req.movementDate()),
                req.fromPotId(), req.toPotId(), resolvedProjectId, req.partyId(),
                blankToNull(req.label()), blankToNull(req.note()),
                claimed, assessed, varianceReason,
                paymentMode, paymentRef, voucherNo, nature, invoiceRef,
                req.bcId(), req.factureId(), moneyKind,
                me.getId());
        // V1.3 (R7): a payment of an invoice never exceeds what is left to pay on it.
        if (req.factureId() != null && "OUT".equals(normalizeType(req.movementType()))) {
            allocations.allocateNew(me, id, req.factureId(), req.partyId(), effectiveAmount);
        } else {
            allocations.settleAccount(me.getOrgId(), id);
        }

        audit.log("CASH_MOVEMENT_CREATED", "cash_movement", id,
                "{\"type\":\"" + normalizeType(req.movementType()) +
                "\",\"amount\":" + effectiveAmount +
                (claimed != null ? ",\"claimedAmount\":" + claimed : "") +
                (assessed != null ? ",\"assessedAmount\":" + assessed : "") +
                (varianceReason != null ? ",\"varianceReason\":\"" + jsonEscape(varianceReason) + "\"" : "") +
                (paymentMode != null ? ",\"paymentMode\":\"" + paymentMode + "\"" : "") +
                (nature      != null ? ",\"nature\":\"" + nature + "\"" : "") +
                (voucherNo   != null ? ",\"voucherNo\":\"" + jsonEscape(voucherNo) + "\"" : "") +
                ",\"status\":\"DRAFT\"}");

        return movementReads.getMovement(auth, id);
    }

    /** T358: nobody said the chantier, the box says it. The account of a subcontractor and the cost read what is written here. */
    private UUID projectOfBoxes(UUID from, UUID to, AppUser me) {
        UUID project = movementInput.lookupProjectFromPot(from, me.getOrgId());
        return project != null ? project : movementInput.lookupProjectFromPot(to, me.getOrgId());
    }

    /** Update a DRAFT movement only. POSTED/VOID → BusinessRuleException. */
    @Transactional
    public MovementResponse updateMovement(Authentication auth, UUID id, UpdateMovementRequest req) {
        AppUser me = cashAccess.currentUser(auth);
        Map<String, Object> row = movementRows.fetchMovementForUpdate(id, me.getOrgId());
        String currentStatus = (String) row.get("status");
        // TASK 1 hardening: POSTED is immutable; VOID is dead. Both reject with
        // a precise French error code so the frontend can show the right message.
        if ("POSTED".equals(currentStatus)) {
            throw new BusinessRuleException("POSTED_IMMUTABLE",
                    "Un mouvement comptabilisé (POSTED) ne peut pas être modifié. " +
                    "Annulez-le (VOID) puis créez un nouveau mouvement.");
        }
        if ("VOID".equals(currentStatus)) {
            throw new BusinessRuleException("MOVEMENT_VOID",
                    "Un mouvement annulé (VOID) ne peut pas être modifié. " +
                    "Créez un nouveau mouvement.");
        }
        if (!"DRAFT".equals(currentStatus)) {
            throw new BusinessRuleException("MOVEMENT_NOT_DRAFT",
                    "Seul un mouvement DRAFT peut être modifié (statut actuel: " + currentStatus + ")");
        }
        allocations.refuseIfInVisa(me.getOrgId(), id);
        if (!"OUT".equals(normalizeType(req.movementType()))) allocations.refuseIfPaysInvoice(me.getOrgId(), id);

        UUID projectId = (UUID) row.get("project_id");
        cashAccess.requireMoneyVisible(me, row);
        cashAccess.requireCanWrite(auth, me, projectId, "update-movement");
        cashAccess.requireUse(me, "CASH_DRAFT", projectId, (UUID) row.get("from_pot_id"), (UUID) row.get("to_pot_id"));

        movementInput.validateMovementInput(req.movementType(), req.amount(), req.movementDate(),
                req.fromPotId(), req.toPotId());
        movementInput.validatePotInOrg(req.fromPotId(), me.getOrgId());
        movementInput.validatePotInOrg(req.toPotId(), me.getOrgId());

        UUID resolvedProjectId = req.projectId() != null ? req.projectId() : projectId != null ? projectId : projectOfBoxes(req.fromPotId(), req.toPotId(), me);
        cashAccess.requireUse(me, "CASH_DRAFT", resolvedProjectId, req.fromPotId(), req.toPotId());

        // V26 enriched fields — only DRAFT accepts updates (already checked above).
        // paymentMode / nature: validate via enum (reject unknown codes with French 400).
        String paymentMode = movementInput.validatePaymentMode(req.paymentMode());
        String nature      = movementInput.validateNature(req.nature());
        String paymentRef  = blankToNull(req.paymentRef());
        String voucherNo   = blankToNull(req.voucherNo());
        String invoiceRef  = blankToNull(req.invoiceRef());

        // TASK 1 — claimed/assessed/variance allowed on DRAFT update (so the
        // caisse can correct a wrong facture amount before posting). Same
        // normalization + validation as createMovement.
        BigDecimal claimed = req.claimedAmount();
        BigDecimal assessed = req.assessedAmount();
        String varianceReason = blankToNull(req.varianceReason());
        if (claimed != null && assessed == null) {
            assessed = claimed;
        }
        BigDecimal effectiveAmount = assessed != null ? assessed : req.amount();
        movementInput.validateClaimedAssessed(claimed, assessed, varianceReason);
        // Re-run validateMovementInput with the effective amount so OUT/IN/TRANSFER
        // pot rules + positivity still hold after the claimed/assessed normalization.
        movementInput.validateMovementInput(req.movementType(), effectiveAmount, req.movementDate(),
                req.fromPotId(), req.toPotId());

        jdbc.update("""
                update cash_movement set
                  movement_type = ?, amount = ?, movement_date = ?,
                  from_pot_id = ?, to_pot_id = ?, project_id = ?, party_id = ?,
                  label = ?, note = ?,
                  claimed_amount = ?, assessed_amount = ?, variance_reason = ?,
                  payment_mode = ?, payment_ref = ?, voucher_no = ?,
                  nature = ?, invoice_ref = ?,
                  money_kind = coalesce(?, case when ? = 'TRANSFER' then 'INTERNAL'
                                                when movement_type = 'TRANSFER' then 'REAL' else money_kind end)
                where id = ? and org_id = ?
                """,
                normalizeType(req.movementType()), effectiveAmount, Date.valueOf(req.movementDate()),
                req.fromPotId(), req.toPotId(), resolvedProjectId, req.partyId(),
                blankToNull(req.label()), blankToNull(req.note()),
                claimed, assessed, varianceReason,
                paymentMode, paymentRef, voucherNo, nature, invoiceRef,
                req.moneyKind() == null || req.moneyKind().isBlank() ? null
                        : movementInput.validateMoneyKind(req.movementType(), req.moneyKind()),
                normalizeType(req.movementType()),
                id, me.getOrgId());
        allocations.followDraft(me.getOrgId(), id, effectiveAmount);

        return movementReads.getMovement(auth, id);
    }

    /**
     * Attach a payment proof (facture / BL / situation) to a movement.
     *
     * TASK 3 rules:
     *   - the movement must still be DRAFT. Our ledger statuses are
     *     DRAFT / POSTED / VOID: a payment waiting for approval is a DRAFT with
     *     a RUNNING process (there is no separate PENDING status — "PENDING" in
     *     the spec maps to exactly that DRAFT+RUNNING state). POSTED is
     *     immutable and VOID is dead → 409, never attach.
     *   - the file MUST land in the project's Finance folder (06_FIN) as a real
     *     Document via {@link DocumentService#upload} — never a storage-only
     *     orphan. The folder is ensured first (created if the project somehow
     *     lacks it, reusing the V8/V9 template convention).
     *   - docType restricted to payment-proof values: FACTURE (default),
     *     SITUATION, BON_LIVRAISON, AUTRE.
     *   - ACL is exactly the folder upload rules: DocumentService.upload
     *     enforces folderAccess(UPLOAD) (06_FIN matrix: owner / project admin /
     *     explicit grants) + project can_upload — same as any upload into the
     *     Finance folder through the documents API.
     *   - movement.document_id is set AND the V20 junction
     *     cash_movement_document is kept in sync (future multi-proof support).
     *   - audit DOCUMENT_ATTACHED_TO_MOVEMENT with document id + docType.
     */
    @Transactional
    public MovementDetailResponse attachDocument(Authentication auth, UUID movementId,
                                                 MultipartFile file, String title, String docType) {
        AppUser me = cashAccess.currentUser(auth);

        // Lock the row: prevents a concurrent post/void between the guard and the link.
        Map<String, Object> row = movementRows.fetchMovementForUpdate(movementId, me.getOrgId());
        String status = (String) row.get("status");
        if (!"DRAFT".equals(status)) {
            throw new BusinessRuleException("MOVEMENT_NOT_EDITABLE",
                    "Impossible de joindre une pièce à un mouvement " + status
                            + " — seul un mouvement en brouillon (DRAFT) est modifiable");
        }
        UUID projectId = (UUID) row.get("project_id");
        if (projectId == null) {
            throw new BadRequestException("PROJECT_REQUIRED",
                    "Le mouvement doit être rattaché à un projet pour y joindre une pièce");
        }
        cashAccess.requireProjectAccess(me, projectId);
        cashAccess.requireCanWrite(auth, me, projectId, "attach-movement-document");

        if (title == null || title.isBlank()) {
            throw new BadRequestException("REQUIRED_FIELDS", "Le titre de la pièce est obligatoire");
        }

        // Ensure the project's Finance folder (06_FIN) exists — never orphan files.
        UUID financeFolderId = ensureFinanceFolder(projectId);

        DocType type = parseAttachmentDocType(docType);

        // Real Document in the Finance folder — DocumentService.upload enforces
        // the folder upload ACL (folderAccess UPLOAD + project can_upload) and
        // stores Document + DocumentRevision atomically.
        // T77: the author adds the first paper of their own request without a right on the Finance folder, which stays closed to them.
        DocumentResponse doc = firstPaperOfAuthor(movementId, me)
                ? documentService.uploadSystemFiled(auth, financeFolderId, title.trim(), type, null, file)
                : documentService.upload(auth, financeFolderId, title.trim(), type, null, null, null, null, file);

        // Link on the movement (single FK per TASK 3) + keep the V20 junction in sync.
        jdbc.update("update cash_movement set document_id = ? where id = ?", doc.id(), movementId);
        jdbc.update("""
                insert into cash_movement_document (movement_id, document_id)
                values (?, ?)
                on conflict (movement_id, document_id) do nothing
                """, movementId, doc.id());

        audit.log("DOCUMENT_ATTACHED_TO_MOVEMENT", "cash_movement", movementId,
                "{\"documentId\":\"" + doc.id() + "\"" +
                ",\"reference\":\"" + jsonEscape(doc.reference()) + "\"" +
                ",\"docType\":\"" + type.name() + "\"" +
                ",\"title\":\"" + jsonEscape(title.trim()) + "\"" +
                ",\"amount\":" + row.get("amount") + "}");

        return movementReads.getMovementDetail(auth, movementId);
    }

    /**
     * Return the project's Finance folder id, creating it if missing.
     * Preference order: exact template code '06_FIN' → any '06%' code → any
     * folder literally named 'Finance'. If none exist (very old projects), one
     * is created with the template convention (code 06_FIN, name Finance,
     * sort_order 6) so the payment proof always has a home.
     */
    /** Never after the visa of the gérant, and never in place of a paper: what was judged does not change. */
    private boolean firstPaperOfAuthor(UUID movementId, AppUser me) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                select m.created_by = ? and m.document_id is null
                       and not exists (select 1 from cash_movement_document d where d.movement_id = m.id)
                       and not exists (select 1 from process_step_instance s where s.instance_id = m.process_instance_id
                                          and s.step_key = 'APPROVE' and s.status = 'DONE')
                  from cash_movement m where m.id = ? and m.org_id = ?
                """, Boolean.class, me.getId(), movementId, me.getOrgId()));
    }

    private UUID ensureFinanceFolder(UUID projectId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                select id from doc_folder
                where project_id = ?
                  and (code = '06_FIN' or code ilike '06%' or lower(name) = 'finance')
                order by (code = '06_FIN') desc, sort_order asc, created_at asc
                limit 1
                """, projectId);
        if (!rows.isEmpty()) {
            return (UUID) rows.get(0).get("id");
        }
        // Safety net: create the Finance folder with the V8/V9 template convention.
        jdbc.queryForObject("""
                insert into doc_folder (project_id, code, name, sort_order)
                values (?, '06_FIN', 'Finance', 6)
                returning id
                """, UUID.class, projectId);
        audit.log("FINANCE_FOLDER_CREATED", "project", projectId,
                "{\"code\":\"06_FIN\",\"name\":\"Finance\"}");
        return jdbc.queryForObject("""
                select id from doc_folder
                where project_id = ? and code = '06_FIN'
                order by created_at desc limit 1
                """, UUID.class, projectId);
    }

    /** Payment-proof docTypes only. Default FACTURE. Unknown → clear French 400. */
    private static DocType parseAttachmentDocType(String raw) {
        if (raw == null || raw.isBlank()) return DocType.FACTURE;
        String t = raw.trim().toUpperCase().replace('-', '_');
        return switch (t) {
            case "FACTURE" -> DocType.FACTURE;
            case "SITUATION" -> DocType.SITUATION;
            case "BON_LIVRAISON", "BL" -> DocType.BON_LIVRAISON;
            case "AUTRE", "OTHER" -> DocType.AUTRE;
            default -> throw new BadRequestException("INVALID_DOC_TYPE",
                    "Type de pièce invalide: " + raw + " — valeurs acceptées : FACTURE, SITUATION, BON_LIVRAISON, AUTRE");
        };
    }
}
