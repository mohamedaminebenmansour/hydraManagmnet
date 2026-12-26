package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.service.PaperFiling;
import tn.hydra.exception.BadRequestException;
import tn.hydra.guard.CompanyLists;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.subcontract.ContractProofs.Stored;
import tn.hydra.subcontract.SubcontractAccess.Header;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** T97 (docs/modules/subcontract/contrat-signe.md): the tab « Contrat » of a subcontractor: signature, approval of the buyer, clauses, who is paid, price rule. */
@Service
public class ContractProofService {

    public enum Paper { CONTRACT, APPROVAL }

    public record Clause(UUID id, String label, boolean present) {}

    public record Person(UUID id, String label) {}

    /** points: what is still missing, with what the company does about it when an attachement is validated. people: only for who may change. */
    public record Page(OffsetDateTime signedAt, String signedBy, LocalDate signedOn, UUID contractDocumentId, String unsignReason, String approval, LocalDate approvedOn, String approvalRef,
                       UUID approvalDocumentId, UUID payeeId, String payeeName, BigDecimal belowClientPct, int version, List<Clause> clauses, List<ControlGate.Point> points,
                       List<ContractProofs.PriceGap> gaps, List<Person> people, boolean canWrite, boolean canSign, boolean canUnsign) {}

    public record Change(String approval, LocalDate approvedOn, String approvalRef, UUID payeeId, BigDecimal belowClientPct, List<UUID> clauses, Integer version) {}

    /** reason: asked only when the company wants one for a contract with open questions (T177, CF7). */
    public record SignRequest(LocalDate signedOn, Integer version, String reason) {}

    private final JdbcTemplate jdbc;
    private final SubcontractAccess access;
    private final ContractService contracts;
    private final ContractProofs proofs;
    private final CompanyLists lists;
    private final ControlGate gate;
    private final PaperFiling papers;
    private final EventLogService audit;
    private final SupplyTermService supply;
    private final ContractFacts facts;

    public ContractProofService(JdbcTemplate jdbc, SubcontractAccess access, ContractService contracts, ContractProofs proofs, CompanyLists lists, ControlGate gate, PaperFiling papers,
                                EventLogService audit, SupplyTermService supply, ContractFacts facts) {
        this.facts = facts;
        this.supply = supply;
        this.jdbc = jdbc;
        this.access = access;
        this.contracts = contracts;
        this.proofs = proofs;
        this.lists = lists;
        this.gate = gate;
        this.papers = papers;
        this.audit = audit;
    }

    @Transactional
    public Page page(AppUser me, UUID contractId) {
        Header h = access.header(me, contractId, SubcontractAccess.READ);
        Stored s = proofs.stored(me, contractId);
        Set<UUID> has = proofs.clauses(contractId);
        boolean write = access.may(me, h.projectId(), SubcontractAccess.WRITE), sign = access.may(me, h.projectId(), SubcontractAccess.VALIDATE);
        List<Clause> clauses = lists.open(me.getOrgId(), CompanyLists.Kind.CLAUSE).stream().filter(c -> !c.stopped() || has.contains(c.id()))
                .map(c -> new Clause(c.id(), c.label(), has.contains(c.id()))).toList();
        List<Person> people = !write ? List.of() : jdbc.query("select id, coalesce(full_name, email) from app_user where org_id = ? and is_active order by 2",
                (rs, n) -> new Person(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId());
        return new Page(s.signedAt(), s.signedBy(), h.signedOn(), s.contractDocument(), s.unsignReason(), s.approval(), s.approvedOn(), s.approvalRef(), s.approvalDocument(), s.payee(),
                s.payeeName(), s.belowPct(), s.version(), clauses, gate.points(me.getOrgId(), proofs.of(me, h, null, Set.of())), proofs.gaps(me, h, s.belowPct()), people, write,
                sign && s.signedAt() == null, sign && s.signedAt() != null && !contracts.validated(me, contractId));
    }

    @Transactional
    public void change(AppUser me, UUID contractId, Change r) {
        access.header(me, contractId, SubcontractAccess.WRITE);
        if (r == null) throw new BadRequestException("SUBCONTRACT_EMPTY", "Formulaire vide.");
        row(me, contractId, r.version());
        if (r.approval() != null && !List.of("NEEDED", "NOT_NEEDED").contains(r.approval())) {
            throw new BadRequestException("SUBCONTRACT_APPROVAL_INVALID", "Dites si l'accord de l'acheteur est nécessaire ou non.");
        }
        boolean needed = "NEEDED".equals(r.approval());
        if (needed && r.approvedOn() != null && (r.approvedOn().isAfter(LocalDate.now(SubcontractAccess.TUNIS)) || r.approvedOn().getYear() < 2000)) {
            throw new BadRequestException("SUBCONTRACT_APPROVAL_DATE", "La date de l'accord ne peut pas être dans le futur.");
        }
        if (r.approvalRef() != null && r.approvalRef().trim().length() > 80) throw new BadRequestException("SUBCONTRACT_APPROVAL_REF", "La référence de l'accord a 80 caractères au plus.");
        BigDecimal pct = r.belowClientPct();
        if (pct != null && (pct.signum() < 0 || pct.compareTo(new BigDecimal("100")) >= 0 || pct.stripTrailingZeros().scale() > 2)) {
            throw new BadRequestException("SUBCONTRACT_BELOW_INVALID", "« Marché moins » est entre 0 et 99,99 %.");
        }
        if (r.payeeId() != null && !Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from app_user where id = ? and org_id = ?)", Boolean.class, r.payeeId(), me.getOrgId()))) {
            throw new BadRequestException("SUBCONTRACT_PAYEE_UNKNOWN", "Personne inconnue : rechargez la page.");
        }
        // SG4: a person cannot take their own name off the contract that pays them.
        UUID payee = proofs.stored(me, contractId).payee();
        if (payee != null && payee.equals(me.getId()) && !payee.equals(r.payeeId())) {
            throw new BusinessRuleException("SUBCONTRACT_PAYEE_SELF", "Ce contrat vous paie : une autre personne doit changer cette ligne.");
        }
        jdbc.update("""
                update sub_contract_check set approval = ?, approved_on = ?, approval_ref = ?, payee_user_id = ?, below_client_pct = ?, version = version + 1, updated_by = ?, updated_at = now()
                 where contract_id = ?
                """, r.approval(), needed ? ContractService.date(r.approvedOn()) : null, needed ? ContractService.blank(r.approvalRef()) : null, r.payeeId(), pct, me.getId(), contractId);
        clauses(me, contractId, r.clauses() == null ? List.of() : r.clauses());
        audit.log("SUBCONTRACT_PROOFS_CHANGED", "sub_contract", contractId, "{}");
    }

    private void clauses(AppUser me, UUID contractId, List<UUID> asked) {
        Set<UUID> known = Set.copyOf(lists.open(me.getOrgId(), CompanyLists.Kind.CLAUSE).stream().map(CompanyLists.Item::id).toList()), has = proofs.clauses(contractId);
        if (!known.containsAll(asked)) throw new BadRequestException("SUBCONTRACT_CLAUSE_UNKNOWN", "Clause inconnue : rechargez la page.");
        for (UUID gone : has) if (!asked.contains(gone)) jdbc.update("delete from sub_contract_clause where contract_id = ? and clause_id = ?", contractId, gone);
        for (UUID c : asked) {
            if (!has.contains(c)) {
                jdbc.update("insert into sub_contract_clause (org_id, contract_id, clause_id, created_by) values (?, ?, ?, ?) on conflict do nothing", me.getOrgId(), contractId, c, me.getId());
            }
        }
    }

    /** SG1: from now on, lines, quantities and prices change only by an avenant, and who brings what does not change (T165). The database refuses the rest (V120). */
    @Transactional
    public void sign(AppUser me, UUID contractId, SignRequest r) {
        Header h = access.header(me, contractId, SubcontractAccess.VALIDATE);
        if (r == null || r.signedOn() == null || r.signedOn().isAfter(LocalDate.now(SubcontractAccess.TUNIS)) || r.signedOn().getYear() < 2000) {
            throw new BadRequestException("SUBCONTRACT_DATE_INVALID", "Indiquez le jour de la signature, pas dans le futur.");
        }
        row(me, contractId, r.version());
        if (proofs.stored(me, contractId).signedAt() != null) throw new BusinessRuleException("SUBCONTRACT_ALREADY_SIGNED", "Ce contrat est déjà marqué signé.");
        List<Found> said = new ArrayList<>(FactService.open(ContractFacts.now(facts.all(me.getOrgId(), h.id()), LocalDate.now(SubcontractAccess.TUNIS))));
        // T39 (PX4): once signed, a price changes only by an avenant. The price above the client's is said here too, not only on the first attachement.
        proofs.of(me, h, null, Set.of()).stream().filter(f -> f.control() == Control.SUB_PRICE_RULE).forEach(said::add);
        gate.pass(me, "sub_contract", h.id(), h.projectId(), said, r.reason());
        supply.sign(me, h);                       // before the mark: a signed contract reads only its own table
        jdbc.update("update sub_contract set signed_on = ?, version = version + 1, updated_by = ?, updated_at = now() where id = ? and org_id = ?",
                ContractService.date(r.signedOn()), me.getId(), h.id(), me.getOrgId());
        jdbc.update("update sub_contract_check set signed_at = now(), signed_by = ?, unsign_reason = null, version = version + 1, updated_by = ?, updated_at = now() where contract_id = ?",
                me.getId(), me.getId(), contractId);
        audit.log("SUBCONTRACT_SIGNED", "sub_contract", contractId, "{\"signedOn\":\"" + r.signedOn() + "\"}");
    }

    /** Marked signed by mistake: possible while no attachement is validated. */
    @Transactional
    public void unsign(AppUser me, UUID contractId, String reason, Integer version) {
        access.header(me, contractId, SubcontractAccess.VALIDATE);
        String why = reason == null ? "" : reason.trim();
        if (why.length() < 3 || why.length() > 300) throw new BadRequestException("REASON_REQUIRED", "Indiquez le motif (3 à 300 caractères).");
        row(me, contractId, version);
        if (contracts.validated(me, contractId)) {
            throw new BusinessRuleException("SUBCONTRACT_SIGNED_USED", "Un attachement est validé sur ce contrat signé : ses prix changent par un avenant.");
        }
        jdbc.update("update sub_contract_check set signed_at = null, signed_by = null, unsign_reason = ?, version = version + 1, updated_by = ?, updated_at = now() where contract_id = ?",
                why, me.getId(), contractId);
        supply.unsign(contractId);
        audit.log("SUBCONTRACT_UNSIGNED", "sub_contract", contractId, "{}");
    }

    @Transactional
    public void scan(Authentication auth, AppUser me, UUID contractId, Paper paper, MultipartFile file) {
        Header h = access.header(me, contractId, SubcontractAccess.WRITE);
        row(me, contractId, null);
        UUID document = papers.file(auth, h.projectId(), "01_ADMIN.MARCHE", (paper == Paper.CONTRACT ? "Contrat signé " : "Accord de l'acheteur ") + h.reference(), DocType.MARCHE, file);
        // Another scan replaces the link; the first document stays in Documents.
        jdbc.update("update sub_contract_check set " + (paper == Paper.CONTRACT ? "contract_document_id" : "approval_document_id")
                + " = ?, version = version + 1, updated_by = ?, updated_at = now() where contract_id = ?", document, me.getId(), contractId);
    }

    /** The one row of the contract, created when needed and held until the end of the transaction. version null: not compared. */
    private void row(AppUser me, UUID contractId, Integer version) {
        jdbc.update("insert into sub_contract_check (contract_id, org_id, updated_by) values (?, ?, ?) on conflict do nothing", contractId, me.getOrgId(), me.getId());
        Integer now = jdbc.queryForObject("select version from sub_contract_check where contract_id = ? for update", Integer.class, contractId);
        if (version != null && !version.equals(now)) ContractService.changed();
    }
}
