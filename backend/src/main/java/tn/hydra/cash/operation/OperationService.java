package tn.hydra.cash.operation;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.CashService;
import tn.hydra.cash.CashService.MovementResponse;
import tn.hydra.cash.PaymentFacade;
import tn.hydra.cash.payable.AllocationService;
import tn.hydra.cash.voucher.PaymentModes;
import tn.hydra.cash.voucher.VoucherReplace;
import tn.hydra.exception.BadRequestException;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;
import tn.hydra.withholding.PaymentWithholding;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Sends what the one form asks, through the services that already write the money: a payment request (PaymentFacade) or a
 * receipt / transfer (CashService). No second way to write money. One key = one operation, whatever the number of clicks.
 */
@Service
public class OperationService {

    /**
     * send: false keeps a draft. replaces: the draft being corrected; a payment sent again is a new request, and the old one
     * is given up in the same transaction (what a visa judged is never changed afterwards). redoes: the cancelled or reversed
     * payment that this one does again (D178). amount: what the third party is settled for; withholding: the tax taken off it (T101), null = the rule of the third party.
     * controlReason: why the person goes on although a check of the company asked (D249).
     */
    public record Request(UUID key, String kind, boolean send, UUID replaces, BigDecimal amount, LocalDate date,
                          UUID fromPotId, UUID toPotId, UUID projectId, UUID partyId, UUID factureId, UUID bcId,
                          String label, String note, BigDecimal claimedAmount, String varianceReason, String noInvoiceReason,
                          String nature, String moneyKind, String invoiceRef, String voucherNo, String paymentMode,
                          String paymentRef, PaymentModes.Choice mode, UUID forPartyId, String deliveryRefs, UUID redoes, PaymentWithholding.Choice withholding, String controlReason, Boolean paper) {

        /** paper: a file goes with this payment, right after it (T431). Before, the server could not know. */
        public Request(UUID key, String kind, boolean send, UUID replaces, BigDecimal amount, LocalDate date, UUID fromPotId, UUID toPotId, UUID projectId, UUID partyId, UUID factureId, UUID bcId,
                       String label, String note, BigDecimal claimedAmount, String varianceReason, String noInvoiceReason, String nature, String moneyKind, String invoiceRef, String voucherNo, String paymentMode,
                       String paymentRef, PaymentModes.Choice mode, UUID forPartyId, String deliveryRefs, UUID redoes, PaymentWithholding.Choice withholding, String controlReason) {
            this(key, kind, send, replaces, amount, date, fromPotId, toPotId, projectId, partyId, factureId, bcId, label, note, claimedAmount, varianceReason, noInvoiceReason, nature, moneyKind, invoiceRef, voucherNo,
                    paymentMode, paymentRef, mode, forPartyId, deliveryRefs, redoes, withholding, controlReason, null);
        }

        /** Without « Pour qui ? » (for us) and without a delivery note. */
        public Request(UUID key, String kind, boolean send, UUID replaces, BigDecimal amount, LocalDate date, UUID fromPotId, UUID toPotId,
                       UUID projectId, UUID partyId, UUID factureId, UUID bcId, String label, String note, BigDecimal claimedAmount,
                       String varianceReason, String noInvoiceReason, String nature, String moneyKind, String invoiceRef, String voucherNo,
                       String paymentMode, String paymentRef, PaymentModes.Choice mode) {
            this(key, kind, send, replaces, amount, date, fromPotId, toPotId, projectId, partyId, factureId, bcId, label, note, claimedAmount,
                    varianceReason, noInvoiceReason, nature, moneyKind, invoiceRef, voucherNo, paymentMode, paymentRef, mode, null, null, null, null, null);
        }
    }

    public record CancelRequest(String reason) {}

    /** state: DRAFT (kept), SENT (waits for its approval), DONE, IN_TRANSIT, CANCELLED. */
    public record Result(UUID id, String state, List<String> warnings) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final CashService cash;
    private final PaymentFacade payments;
    private final AllocationService allocations;
    private final EventLogService audit;
    private final DeliveryRefs deliveries;
    private final VoucherReplace replaced;
    private final PaymentWithholding withholdings;
    private final PayChecks checks;

    public OperationService(JdbcTemplate jdbc, AppUserRepository users, CashService cash, PaymentFacade payments,
                            AllocationService allocations, EventLogService audit, DeliveryRefs deliveries, VoucherReplace replaced,
                            PaymentWithholding withholdings, PayChecks checks) {
        this.checks = checks;
        this.withholdings = withholdings;
        this.replaced = replaced;
        this.jdbc = jdbc;
        this.users = users;
        this.cash = cash;
        this.payments = payments;
        this.allocations = allocations;
        this.audit = audit;
        this.deliveries = deliveries;
    }

    @Transactional
    public Result save(Authentication auth, Request r) {
        AppUser me = me(auth);
        if (r == null || r.key() == null) throw new BadRequestException("KEY_REQUIRED", "Rechargez la page, puis réessayez.");
        String kind = OperationQuery.kind(r.kind());
        if (r.forPartyId() != null) forWhom(me, kind, r);
        // A second click waits here for the first one, then gets its answer.
        if (jdbc.update("insert into cash_operation_key (org_id, client_key, created_by) values (?, ?, ?) on conflict do nothing",
                me.getOrgId(), r.key(), me.getId()) == 0) {
            return already(auth, me, r.key());
        }
        Result done = "OUT".equals(kind) && r.send() ? pay(auth, me, r) : write(auth, me, kind, r);
        jdbc.update("update cash_operation_key set movement_id = ? where org_id = ? and client_key = ?", done.id(), me.getOrgId(), r.key());
        return done;
    }

    private Result pay(Authentication auth, AppUser me, Request r) {
        if (!can(auth, "PERM_CASH_SUBMIT")) throw new AccessDeniedException("CASH_SUBMIT");
        DeliveryRefs.require(r);
        UUID proof = r.replaces() != null ? giveUp(me, r.replaces(), "Corrigée et renvoyée", true)
                : r.redoes() != null && !replaced.hasBon(me, r.redoes()) ? replaced.ticket(me, r.redoes()) : null;
        UUID party = r.partyId();
        UUID project = r.projectId();
        UUID bc = r.bcId();
        String invoiceRef = r.invoiceRef();
        if (r.factureId() != null) {
            Map<String, Object> f = jdbc.queryForList("""
                    select reference, project_id, supplier_party_id, bc_id from facture
                     where id = ? and org_id = ? and hydra_sees_project(project_id, ?, 'CASH_SUBMIT')
                    """, r.factureId(), me.getOrgId(), me.getId()).stream().findFirst()
                    .orElseThrow(() -> new ResourceNotFoundException("FACTURE_NOT_FOUND", "Facture introuvable"));
            project = (UUID) f.get("project_id");
            party = party == null ? (UUID) f.get("supplier_party_id") : party;
            bc = bc == null ? (UUID) f.get("bc_id") : bc;
            invoiceRef = (String) f.get("reference");
        }
        PaymentWithholding.Proposal tax = tax(me, r, party);
        BigDecimal net = tax == null ? r.amount() : tax.net();
        OperationPreview.Ask asked = net == null ? null : new OperationPreview.Ask("OUT", net, r.fromPotId(), null, project, party, r.factureId(), r.nature(), r.paymentMode(),
                r.replaces(), day(r), r.forPartyId(), r.deliveryRefs(), r.moneyKind(), bc != null, Boolean.TRUE.equals(r.paper()) || proof != null, r.noInvoiceReason() != null && !r.noInvoiceReason().isBlank(),
                r.withholding(), r.paymentRef(), r.voucherNo());
        List<ControlGate.Found> odd = asked == null ? List.of() : checks.found(me, asked, r.amount());
        Optional<String> sum = asked == null ? Optional.empty() : checks.reckoning(me, asked, r.amount());       // both before the payment is written: it must not see itself
        PaymentFacade.SubmitPaymentResponse sent = payments.submitPayment(auth, new PaymentFacade.SubmitPaymentRequest(
                r.fromPotId(), net, day(r), project, party, r.label(), r.note(), claimed(r, net), net, r.varianceReason(),
                r.paymentMode(), r.paymentRef(), r.voucherNo(), r.nature(), invoiceRef, bc, r.factureId(), r.noInvoiceReason(), r.mode(), r.moneyKind()),
                id -> withhold(me, id, r, tax));
        sum.ifPresent(x -> jdbc.update("update payment_voucher set reckoning = ?::jsonb where movement_id = ? and org_id = ?", x, sent.movement().id(), me.getOrgId()));
        checks.pass(me, sent.movement().id(), project, party, odd, r.controlReason());
        if (proof != null) {
            cash.linkProof(sent.movement().id(), me.getOrgId(), proof);
            // OP3: the photo sent with the draft is the bon itself.
            jdbc.update("update payment_voucher set proof_document_id = ?, proof_by = ?, proof_at = now() where movement_id = ? and org_id = ? and own_number is not null", proof, me.getId(), sent.movement().id(), me.getOrgId());
        }
        if (r.redoes() != null) replaced.write(me, sent.movement().id(), r.redoes(), true);
        else if (r.replaces() != null) replaced.write(me, sent.movement().id(), r.replaces(), false);
        payFor(me, sent.movement().id(), r.forPartyId());
        deliveries.write(me.getOrgId(), sent.movement().id(), refs(r));
        return new Result(sent.movement().id(), "SENT", withPhoto(sent.warnings(), odd));
    }

    /** The one check that is repaired after the sending: the photo of the paper may still be added. The others were read before pressing. */
    private static List<String> withPhoto(List<String> said, List<ControlGate.Found> odd) {
        return java.util.stream.Stream.concat(said.stream(), odd.stream().filter(f -> f.control() == Control.PAY_HAND_PHOTO).map(ControlGate.Found::text)).toList();
    }

    private Result write(Authentication auth, AppUser me, String kind, Request r) {
        if (!can(auth, "PERM_CASH_DRAFT")) throw new AccessDeniedException("CASH_DRAFT");
        boolean out = "OUT".equals(kind);
        PaymentWithholding.Proposal tax = out ? tax(me, r, r.partyId()) : null;
        BigDecimal net = tax == null ? r.amount() : tax.net();
        BigDecimal assessed = out ? net : null;
        BigDecimal claimed = out ? claimed(r, net) : null;
        List<ControlGate.Found> odd = "IN".equals(kind) && r.send() && r.partyId() != null ? checks.received(me, new OperationPreview.Ask(kind, r.amount(), null, r.toPotId(), r.projectId(), r.partyId(), null, null, r.paymentMode(), r.replaces(), day(r) == null ? LocalDate.now() : day(r),
                null, null, r.moneyKind(), false, false, false, null, r.paymentRef(), r.voucherNo())) : List.of();      // read before the money is written
        String mode = r.paymentMode();
        MovementResponse m;
        if (r.replaces() != null) {
            m = cash.updateMovement(auth, r.replaces(), new CashService.UpdateMovementRequest(kind, net, day(r), r.fromPotId(),
                    r.toPotId(), r.projectId(), r.partyId(), r.label(), r.note(), mode, r.paymentRef(), r.voucherNo(),
                    r.nature(), r.invoiceRef(), claimed, assessed, r.varianceReason(), r.moneyKind()));
        } else {
            m = cash.createMovement(auth, new CashService.CreateMovementRequest(kind, net, day(r), r.fromPotId(), r.toPotId(),
                    r.projectId(), r.partyId(), r.label(), r.note(), null, claimed, assessed, r.varianceReason(), mode, r.paymentRef(),
                    r.voucherNo(), r.nature(), r.invoiceRef(), r.bcId(), r.factureId(), r.moneyKind()));
        }
        if (out) {
            withhold(me, m.id(), r, tax);
            payFor(me, m.id(), r.forPartyId());
            reason(me, m.id(), r.noInvoiceReason());
        }
        deliveries.write(me.getOrgId(), m.id(), out ? refs(r) : List.of());
        if (r.send()) checks.pass(me, m.id(), r.projectId(), r.partyId(), odd, r.controlReason());
        if (!r.send()) return new Result(m.id(), "DRAFT", List.of());
        if (!can(auth, "PERM_CASH_POST")) throw new AccessDeniedException("CASH_POST");
        String status = cash.postMovement(auth, m.id(), false).status();
        return new Result(m.id(), "IN_TRANSIT".equals(status) ? "IN_TRANSIT" : "DONE", List.of());
    }

    /** RS4: what the same form showed before sending. An advance settles nothing yet, so nothing is withheld on it. */
    private PaymentWithholding.Proposal tax(AppUser me, Request r, UUID party) {
        return "ADVANCE".equals(r.moneyKind()) ? null : withholdings.propose(me.getOrgId(), party, r.factureId(), r.amount(), day(r), r.withholding());
    }

    private void withhold(AppUser me, UUID movementId, Request r, PaymentWithholding.Proposal tax) {
        withholdings.write(me, movementId, factureOf(me, movementId), tax, r.withholding());
        if (tax != null && tax.applies()) allocations.checkAtPosting(me.getOrgId(), movementId);
    }

    /** A draft corrected keeps the invoice it was made for. */
    private UUID factureOf(AppUser me, UUID movementId) {
        return jdbc.queryForList("select facture_id from payment_allocation where movement_id = ? and org_id = ? limit 1", UUID.class, movementId, me.getOrgId()).stream().findFirst().orElse(null);
    }

    /** « Demandé » and « réglé » are both before the tax: their difference must not move with it. */
    private static BigDecimal claimed(Request r, BigDecimal net) {
        return r.claimedAmount() == null ? net : r.claimedAmount().subtract(r.amount().subtract(net));
    }

    /** ST16 « Pour qui ? »: a payment only, to another third party than the one paid, of this company. */
    private void forWhom(AppUser me, String kind, Request r) {
        if (!"OUT".equals(kind)) throw new BadRequestException("PAY_FOR_NOT_PAYMENT", "« Pour qui ? » se dit seulement pour un paiement.");
        if (r.forPartyId().equals(r.partyId())) {
            throw new BadRequestException("PAY_FOR_SAME_PARTY", "« Pour qui ? » : choisissez un autre tiers que celui que vous payez, ou « Pour nous ».");
        }
        if (jdbc.queryForObject("select count(*) from party where id = ? and org_id = ? and active", Integer.class, r.forPartyId(), me.getOrgId()) == 0) {
            throw new BadRequestException("PAY_FOR_INVALID", "« Pour qui ? » : ce tiers n'existe pas ou n'est plus actif. Rechargez la page.");
        }
    }

    /** Written on the draft, before any visa or posting, so what the visa sees is what is kept. Null = for us (a corrected draft may drop it). */
    private void payFor(AppUser me, UUID movementId, UUID forPartyId) {
        jdbc.update("update cash_movement set for_party_id = ? where id = ? and org_id = ? and status = 'DRAFT' and for_party_id is distinct from ?",
                forPartyId, movementId, me.getOrgId(), forPartyId);
    }

    /** T57 (PS4): the reason typed on a draft is kept with it, as on a payment sent at once. */
    private void reason(AppUser me, UUID movementId, String reason) {
        String words = reason == null || reason.isBlank() ? null : reason.trim();
        jdbc.update("update cash_movement set no_invoice_reason = ? where id = ? and org_id = ? and status = 'DRAFT' and no_invoice_reason is distinct from ?",
                words, movementId, me.getOrgId(), words);
    }

    @Transactional
    public Result cancel(Authentication auth, UUID id, String reason) {
        AppUser me = me(auth);
        giveUp(me, id, reason == null || reason.isBlank() ? "Demande abandonnée" : reason.trim(), false);
        return new Result(id, "CANCELLED", List.of());
    }

    /** DRAFT → VOID by its author or the gérant. Never while a visa is running. Gives back the proof file, to keep it. */
    private UUID giveUp(AppUser me, UUID id, String reason, boolean payment) {
        Map<String, Object> m = jdbc.queryForList("""
                select status, created_by, movement_type, document_id, amount from cash_movement where id = ? and org_id = ? for update
                """, id, me.getOrgId()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("MOVEMENT_NOT_FOUND", "Opération introuvable"));
        if (!me.getId().equals(m.get("created_by")) && !Boolean.TRUE.equals(me.getIsOwner())) {
            throw new AccessDeniedException("Seul l'auteur de la demande, ou le gérant, peut l'abandonner.");
        }
        if (!"DRAFT".equals(m.get("status")) || payment && !"OUT".equals(m.get("movement_type"))) {
            throw new BusinessRuleException("MOVEMENT_NOT_DRAFT", "Cette opération n'est plus un brouillon : elle ne s'abandonne pas.");
        }
        allocations.refuseIfInVisa(me.getOrgId(), id);
        jdbc.update("update cash_movement set status = 'VOID', voided_by = ?, voided_at = now(), void_reason = ? where id = ? and org_id = ?",
                me.getId(), reason, id, me.getOrgId());
        audit.log("CASH_DRAFT_CANCELLED", "cash_movement", id, "{\"amount\":" + m.get("amount") + ",\"resent\":" + payment + "}");
        return (UUID) m.get("document_id");
    }

    private Result already(Authentication auth, AppUser me, UUID key) {
        UUID id = jdbc.queryForList("select movement_id from cash_operation_key where org_id = ? and client_key = ? and created_by = ?",
                UUID.class, me.getOrgId(), key, me.getId()).stream().findFirst()
                .orElseThrow(() -> new BusinessRuleException("KEY_USED", "Cette opération a déjà été envoyée."));
        MovementResponse m = cash.getMovement(auth, id);
        String state = switch (m.status()) {
            case "POSTED" -> "DONE";
            case "DRAFT" -> m.processInstanceId() == null ? "DRAFT" : "SENT";
            case "VOID" -> "CANCELLED";
            default -> m.status();
        };
        return new Result(id, state, List.of());
    }

    /** The invoice already names its delivery (BL5): a number typed beside it would be a second source. */
    private static List<String> refs(Request r) {
        return r.factureId() == null ? DeliveryRefs.read(r.deliveryRefs()) : List.of();
    }

    private static LocalDate day(Request r) {
        return r.date() == null ? LocalDate.now() : r.date();
    }

    private static boolean can(Authentication auth, String permission) {
        return auth.getAuthorities().stream().anyMatch(a -> permission.equals(a.getAuthority()));
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
    }
}
