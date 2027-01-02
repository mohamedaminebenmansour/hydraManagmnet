package tn.hydra.cash;

import tn.hydra.event.DomainEventService;
import tn.hydra.event.EventType;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.movement.CashAccess;
import tn.hydra.cash.movement.MoneyDay;
import tn.hydra.cash.payable.AllocationService;
import tn.hydra.cash.voucher.PaymentModes;
import tn.hydra.cash.voucher.VoucherService;
import tn.hydra.process.ApprovalRuleService;
import tn.hydra.process.ProcessService;
import tn.hydra.process.RuleMatcher;
import tn.hydra.purchase.PurchaseOrderService;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;
import tn.hydra.withholding.PaymentWithholding;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * ============================================================================
 *  PaymentFacade — orchestrates the "submit payment" flow.
 * ============================================================================
 *
 *  Single responsibility: turn a user request "I want to pay X TND to party Y
 *  from chantier Z" into a (DRAFT movement) + (running PAYMENT_APPROVAL process)
 *  pair, atomically.
 *
 *  Dependency direction (no cycles):
 *
 *      PaymentFacade ──▶ CashService      (create the DRAFT movement)
 *      PaymentFacade ──▶ ProcessService   (start the workflow)
 *      ProcessService ──▶ CashService     (auto-post on COMPLETED — see hook)
 *      CashService    ──▶ (no ProcessService dep — stays pure)
 *
 *  No REST entry of its own (T291b): /api/cash/operations for the office, the entry of the site for its tickets.
 *
 *  v1 scope: only OUT (supplier/subcontractor payments).
 *  v2 may extend to TRANSFER (central → chantier top-ups requiring approval).
 * ============================================================================
 */
@Service
public class PaymentFacade {

    private final CashService cashService;
    private final ProcessService processService;
    private final ApprovalRuleService approvalRuleService;
    private final AppUserRepository users;
    private final EventLogService audit;
    private final PurchaseOrderService purchaseOrders;

    @org.springframework.beans.factory.annotation.Value("${hydra.payments.require-stock-match:false}")
    private boolean requireStockMatch;

    private final DomainEventService domainEvents;
    private final tn.hydra.cash.rib.PartyRibRules ribs;
    private final VoucherService vouchers;
    private final tn.hydra.cash.circuit.PayTotal totals;
    private final PaymentWithholding withholdings;
    private final AllocationService allocations;
    private final CashAccess cashAccess;

    public PaymentFacade(CashService cashService,
                         ProcessService processService,
                         ApprovalRuleService approvalRuleService,
                         AppUserRepository users,
                         EventLogService audit,
                         PurchaseOrderService purchaseOrders,
            DomainEventService domainEvents,
                         tn.hydra.cash.rib.PartyRibRules ribs,
                         VoucherService vouchers,
                         tn.hydra.cash.circuit.PayTotal totals, PaymentWithholding withholdings, AllocationService allocations, CashAccess cashAccess) {
        this.cashAccess = cashAccess;
        this.withholdings = withholdings;
        this.allocations = allocations;
        this.totals = totals;
        this.vouchers = vouchers;
        this.ribs = ribs;
        this.domainEvents = domainEvents;
        this.cashService = cashService;
        this.processService = processService;
        this.approvalRuleService = approvalRuleService;
        this.users = users;
        this.audit = audit;
        this.purchaseOrders = purchaseOrders;
    }

    // ══════════════════════════════════════════════════════════════
    //  REQUEST / RESPONSE RECORDS
    // ══════════════════════════════════════════════════════════════

    /**
     * What a payment asks. No address of its own: the office uses /api/cash/operations, the site its entry (T291b).
     * Mirrors CreateMovementRequest but pinned to OUT (fromPotId only) —
     * the facade injects movement_type=OUT and processInstanceId=null,
     * then links the process after starting it.
     *
     * Claimed vs assessed (TASK 1):
     *   - claimedAmount  = what the party asked (facture/situation);
     *   - assessedAmount = what the company accepts to pay — the amount the
     *     caisse will POST;
     *   - varianceReason REQUIRED when claimed != assessed (service-enforced,
     *     DB check chk_cm_variance_reason is the safety net);
     *   - amount stays accepted for backward compatibility with the B5 short
     *     form: when claimed/assessed are omitted, amount IS the assessed value.
     *
     * V26 enriched fields (Tunisian état de caisse — all optional):
     *   - paymentMode : ESPECE | CHEQUE | VIREMENT | VERSEMENT | MANDAT | AUTRE
     *   - paymentRef  : n° chèque / réf virement / réf mandat (free text)
     *   - voucherNo   : Bon N° (petty-cash voucher best practice)
     *   - nature      : ALIM_CAISSE | SOUS_TRAITANCE | MATERIEL | TRANSPORT |
     *                   MAIN_OEUVRE | LOCATION | LABO | CARBURANT | DIVERS
     *   - invoiceRef  : réf facture / situation du tiers (optional)
     */
    public record SubmitPaymentRequest(
            UUID fromPotId,
            java.math.BigDecimal amount,
            java.time.LocalDate movementDate,
            UUID projectId,
            UUID partyId,
            String label,
            String note,
            java.math.BigDecimal claimedAmount,
            java.math.BigDecimal assessedAmount,
            String varianceReason,
            // V26 enriched fields — Tunisian état de caisse (all optional)
            String paymentMode,
            String paymentRef,
            String voucherNo,
            String nature,
            String invoiceRef,
            UUID bcId,
            UUID factureId,
            // V1.3 (D143): why a supplier is paid without an invoice
            String noInvoiceReason,
            // V1.9 (D150): the company's own payment mode and its fields; wins over paymentMode / paymentRef
            PaymentModes.Choice mode,
            // T25 (CB8): REAL (default) or ADVANCE, « avance à justifier », followed per person and not a cost
            String moneyKind
    ) {
        /** The same payment for the net that leaves: « demandé » and « réglé » are both before the tax, their difference does not move. */
        SubmitPaymentRequest settledFor(java.math.BigDecimal net, java.math.BigDecimal tax) {
            return new SubmitPaymentRequest(fromPotId, net, movementDate, projectId, partyId, label, note, claimedAmount == null ? net : claimedAmount.subtract(tax), net,
                    varianceReason, paymentMode, paymentRef, voucherNo, nature, invoiceRef, bcId, factureId, noInvoiceReason, mode, moneyKind);
        }

        /** Before T25 (always a real payment). */
        public SubmitPaymentRequest(UUID fromPotId, java.math.BigDecimal amount, java.time.LocalDate movementDate,
                                    UUID projectId, UUID partyId, String label, String note,
                                    java.math.BigDecimal claimedAmount, java.math.BigDecimal assessedAmount,
                                    String varianceReason, String paymentMode, String paymentRef, String voucherNo,
                                    String nature, String invoiceRef, UUID bcId, UUID factureId, String noInvoiceReason,
                                    PaymentModes.Choice mode) {
            this(fromPotId, amount, movementDate, projectId, partyId, label, note, claimedAmount, assessedAmount,
                    varianceReason, paymentMode, paymentRef, voucherNo, nature, invoiceRef, bcId, factureId, noInvoiceReason, mode, null);
        }

        /** Before V1.9 (the family of the mode only). */
        public SubmitPaymentRequest(UUID fromPotId, java.math.BigDecimal amount, java.time.LocalDate movementDate,
                                    UUID projectId, UUID partyId, String label, String note,
                                    java.math.BigDecimal claimedAmount, java.math.BigDecimal assessedAmount,
                                    String varianceReason, String paymentMode, String paymentRef, String voucherNo,
                                    String nature, String invoiceRef, UUID bcId, UUID factureId, String noInvoiceReason) {
            this(fromPotId, amount, movementDate, projectId, partyId, label, note, claimedAmount, assessedAmount,
                    varianceReason, paymentMode, paymentRef, voucherNo, nature, invoiceRef, bcId, factureId, noInvoiceReason, null, null);
        }

        /** Before V1.3 (no reason). */
        public SubmitPaymentRequest(UUID fromPotId, java.math.BigDecimal amount, java.time.LocalDate movementDate,
                                    UUID projectId, UUID partyId, String label, String note,
                                    java.math.BigDecimal claimedAmount, java.math.BigDecimal assessedAmount,
                                    String varianceReason, String paymentMode, String paymentRef, String voucherNo,
                                    String nature, String invoiceRef, UUID bcId, UUID factureId) {
            this(fromPotId, amount, movementDate, projectId, partyId, label, note, claimedAmount, assessedAmount,
                    varianceReason, paymentMode, paymentRef, voucherNo, nature, invoiceRef, bcId, factureId, null, null, null);
        }
    }

    /**
     * Response: the new DRAFT movement + the running process instance id.
     * The frontend uses processInstanceId to deep-link to the timeline view
     * and show the "En cours d'approbation" badge next to the movement.
     */
    public record SubmitPaymentResponse(
            CashService.MovementResponse movement,
            UUID processInstanceId,
            List<String> warnings
    ) {
        /** Backward-compatible 2-field constructor (empty warnings). */
        public SubmitPaymentResponse(CashService.MovementResponse movement, UUID processInstanceId) {
            this(movement, processInstanceId, List.of());
        }
    }

    // ══════════════════════════════════════════════════════════════
    //  SUBMIT PAYMENT
    // ══════════════════════════════════════════════════════════════

    /**
     * Orchestration:
     *   (a) create DRAFT OUT movement via CashService (processInstanceId=null)
     *   (b) start PAYMENT_APPROVAL workflow with subjectType=CASH_MOVEMENT,
     *       subjectId=movement.id
     *   (c) link: UPDATE movement.process_instance_id = instance.id
     *   (d) audit CASH_MOVEMENT_SUBMITTED
     *   (e) return movement + processInstanceId
     *
     * All in one @Transactional — if any step fails, the DRAFT movement +
     * the process instance both roll back. No orphans.
     */
    @Transactional
    public SubmitPaymentResponse submitPayment(Authentication auth, SubmitPaymentRequest req) {
        return submitPayment(auth, req, (PaymentWithholding.Choice) null);
    }

    /** T291b: the amount is what the third party is settled for; the tax of its rule is kept, as in the form of the office. choice: null = that rule. */
    @Transactional
    public SubmitPaymentResponse submitPayment(Authentication auth, SubmitPaymentRequest req, PaymentWithholding.Choice choice) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
        java.math.BigDecimal settled = req.assessedAmount() != null ? req.assessedAmount() : req.amount();
        PaymentWithholding.Proposal tax = advance(req) ? null
                : withholdings.propose(me.getOrgId(), req.partyId(), req.factureId(), settled, req.movementDate() == null ? java.time.LocalDate.now() : req.movementDate(), choice);
        SubmitPaymentRequest net = tax == null || !tax.applies() ? req : req.settledFor(tax.net(), settled.subtract(tax.net()));
        return submitPayment(auth, net, id -> {
            withholdings.write(me, id, req.factureId(), tax, choice);
            if (tax != null && tax.applies()) allocations.checkAtPosting(me.getOrgId(), id);
        });
    }

    /** onDraft: what the caller still writes on the payment before its visa starts (the tax withheld, T101). */
    @Transactional
    public SubmitPaymentResponse submitPayment(Authentication auth, SubmitPaymentRequest req, Consumer<UUID> onDraft) {
        MoneyDay.require(req.movementDate());
        boolean advance = advance(req);
        PaymentModes.Resolved mode = vouchers.resolve(auth, req.mode(), req.paymentMode(), req.paymentRef(), req.fromPotId());
        // (a) Create the DRAFT OUT movement — CashService does all validation
        //     (pot in org, project access, amount > 0, date set, type=OUT)
        CashService.CreateMovementRequest draftReq = new CashService.CreateMovementRequest(
                "OUT",                          // pinned: OUT for v1
                req.amount(),                   // legacy fallback — synced to assessed in CashService
                req.movementDate(),
                req.fromPotId(),
                null,                           // toPotId null for OUT
                req.projectId(),
                req.partyId(),
                req.label(),
                req.note(),
                null,                           // processInstanceId set in step (c)
                req.claimedAmount(),
                req.assessedAmount(),
                req.varianceReason(),
                // V26 enriched fields — Tunisian état de caisse (pass-through; CashService validates)
                mode.kind(),
                mode.reference(),
                req.voucherNo(),
                req.nature(),
                req.invoiceRef(),
                req.bcId(),
                req.factureId(),
                advance ? "ADVANCE" : "REAL"
        );
        CashService.MovementResponse movement = cashService.createMovement(auth, draftReq);
        onDraft.accept(movement.id());
        // V1.5 (D145): the RIB of the payee, before the visa starts.
        List<String> ribWarnings = ribs.beforePayment(movement.orgId(), movement.partyId(), movement.paymentMode());
        boolean withoutInvoice = req.factureId() == null && !advance
                && cashService.noteSupplierWithoutInvoice(movement.id(), movement.orgId(), req.noInvoiceReason());

        // Early warning: refuse now if the caisse can't cover it. The locked check
        // when the movement is POSTED (end of the approval) is the one that counts.
        cashService.requireSufficientBalance(movement.fromPotId(), movement.orgId(), movement.amount(), false);

        // Resolve project + user for the process start
        AppUser me = users.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
        UUID projectId = movement.projectId();
        if (projectId == null) {
            // OUT movement on a PROJECT pot — projectId resolved by CashService from the pot
            // But if the user passed a COMPANY pot without projectId, we can't start a process.
            throw new tn.hydra.common.BusinessRuleException(
                    "PROJECT_REQUIRED_FOR_PAYMENT",
                    "Choisissez le chantier de ce paiement, ou « Siège » pour un frais de bureau ou un impôt : c'est lui qui dit qui valide.");
        }

        cashAccess.requireUse(me, "CASH_SUBMIT", projectId, movement.fromPotId());

        // (b) Resolve the approval rule that governs this payment and start it.
        //     ApprovalRuleService + RuleMatcher pick the template by
        //     subject_type=CASH_PAYMENT + conditions (amount, nature, payment_mode)
        //     + per-chantier whitelist; startByTemplateId runs the same checks as
        //     start() but from an already-resolved id. If no rule matches, never
        //     start a process — a payment must not exist without an approval flow
        //     (the OUT movement is posted only when the process reaches COMPLETED,
        //     via the existing cash hook in completeStep — unchanged).
        //     The amount compared is the total to this person (or of the payments without a name) on this chantier in 30 days (D138, D274): several small payments are one big one.
        totals.lock(me.getOrgId(), projectId, movement.partyId());
        RuleMatcher.PaymentFacts facts = new RuleMatcher.PaymentFacts(projectId,
                totals.with(me.getOrgId(), projectId, movement.partyId(), movement.nature(), movement.amount(), movement.movementDate(), movement.id()), movement.nature(), movement.paymentMode());
        UUID templateId = approvalRuleService.findRule(me.getOrgId(), "CASH_PAYMENT", facts)
                .orElseThrow(() -> new tn.hydra.common.BusinessRuleException(
                        "NO_APPROVAL_RULE",
                        "Aucune règle d'approbation ne s'applique à ce paiement sur ce chantier"));
        ProcessService.StartProcessResponse started = processService.startByTemplateId(
                auth, projectId, templateId, "CASH_MOVEMENT", movement.id());

        // (c) Link the movement to the process instance
        cashService.linkProcessInstance(movement.id(), started.id(), me.getOrgId());

        // (d) Audit (separate from CASH_MOVEMENT_CREATED emitted by createMovement)
        //     claimed/assessed/variance are part of the audit story: the owner
        //     must see WHAT WAS ASKED vs WHAT WAS PAID in the timeline.
        String variance = movement.varianceReason() == null ? ""
                : movement.varianceReason().replace("\\", "\\\\").replace("\"", "\\\"");
        audit.log("CASH_MOVEMENT_SUBMITTED", "cash_movement", movement.id(),
                "{\"processInstance\":\"" + started.id() +
                "\",\"projectId\":\"" + projectId + "\"" +
                ",\"amount\":" + movement.amount() +
                (movement.claimedAmount() != null ? ",\"claimedAmount\":" + movement.claimedAmount() : "") +
                (movement.assessedAmount() != null ? ",\"assessedAmount\":" + movement.assessedAmount() : "") +
                (movement.varianceReason() != null ? ",\"varianceReason\":\"" + variance + "\"" : "") +
                (movement.paymentMode()   != null ? ",\"paymentMode\":\""   + movement.paymentMode()   + "\"" : "") +
                (movement.nature()        != null ? ",\"nature\":\""          + movement.nature()        + "\"" : "") +
                (movement.voucherNo()     != null ? ",\"voucherNo\":\""       + movement.voucherNo().replace("\\", "\\\\").replace("\"", "\\\"") + "\"" : "") +
                ",\"fromPot\":\"" + movement.fromPotId() + "\"}");

        // (e) Return — refetch the movement so processInstanceId is populated
        CashService.MovementResponse linked = cashService.getMovement(auth, movement.id());

        // Part 3.3 — soft material-proof warnings (never blocks unless flag is on)
        List<String> warnings = computePaymentWarnings(auth, req, started.warnings());
        warnings.addAll(ribWarnings);
        if (withoutInvoice) {
            warnings.add("Fournisseur payé sans facture : le paiement reste dans « Sans facture » jusqu'à ce que la "
                    + "facture soit liée.");
        }

        // V1.9 (D150): the « bon pour paiement » takes its number last, so the counter is locked for a moment only.
        vouchers.open(me, movement.id(), movement.movementDate(), mode, movement.voucherNo());

        // Domain event (same transaction): the payment exists and its approval has started.
        domainEvents.publish(movement.orgId(), EventType.PAYMENT_SUBMITTED, "cash_movement", movement.id(),
                projectId, DomainEventService.payload("movementId", movement.id(), "processInstanceId", started.id(),
                        "amount", movement.amount(), "fromPotId", movement.fromPotId()));

        return new SubmitPaymentResponse(linked, started.id(), warnings);
    }

    /** T25 (CB8): a payment is real, or an advance to justify: it needs its beneficiary and has no invoice. */
    private static boolean advance(SubmitPaymentRequest req) {
        String kind = req.moneyKind() == null || req.moneyKind().isBlank() ? "REAL" : req.moneyKind().trim().toUpperCase();
        if ("REAL".equals(kind)) return false;
        if (!"ADVANCE".equals(kind)) {
            throw new tn.hydra.exception.BadRequestException("MONEY_KIND_INVALID", "Un paiement est un paiement réel ou une avance à justifier.");
        }
        if (req.partyId() == null) {
            throw new tn.hydra.exception.BadRequestException("ADVANCE_PARTY_REQUIRED", "Une avance a un bénéficiaire : choisissez la personne.");
        }
        if (req.factureId() != null) {
            throw new tn.hydra.exception.BadRequestException("ADVANCE_WITH_INVOICE", "Une facture se paie, elle ne s'avance pas : choisissez « Paiement ».");
        }
        return true;
    }

    // ══════════════════════════════════════════════════════════════
    //  PART 3.3 — Soft material-proof warnings
    // ══════════════════════════════════════════════════════════════

    /**
     * Compute advisory warnings for material proof when submitting a payment.
     *
     * Rules (Part 3.3):
     *   - If bcId is null → skip material checks (no warning about missing BC).
     *   - If bcId present → call PurchaseOrderService.matchForBc(auth, bcId)
     *     and for each BC line whose status != MATCHED, add a French advisory.
     *   - matchForBc failures: log + swallow (payment still 200).
     *   - If hydra.payments.require-stock-match=true AND warnings non-empty
     *     from material checks → throw 409 STOCK_MATCH_REQUIRED (hard gate).
     *
     * Returns the combined list: process-level warnings + material warnings.
     * NEVER blocks unless the flag is explicitly true.
     */
    private List<String> computePaymentWarnings(Authentication auth,
                                                  SubmitPaymentRequest req,
                                                  List<String> processWarnings) {
        List<String> warnings = new ArrayList<>(processWarnings);

        if (req.bcId() == null) {
            return warnings; // No BC linked → skip material checks (amendment #2)
        }

        List<String> materialWarnings = purchaseOrders.computeMaterialWarnings(auth, req.bcId());
        warnings.addAll(materialWarnings);

        // Hard gate (default OFF — hydra.payments.require-stock-match=false)
        if (requireStockMatch && !materialWarnings.isEmpty()) {
            throw new tn.hydra.common.BusinessRuleException("STOCK_MATCH_REQUIRED",
                    "Rapprochement stock non conforme — " + materialWarnings.size()
                            + " ligne(s) en alerte. Activez le rapprochement ou corrigez les écarts.");
        }

        return warnings;
    }
}
