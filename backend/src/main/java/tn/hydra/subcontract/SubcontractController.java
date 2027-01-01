package tn.hydra.subcontract;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T24 (docs/modules/subcontract/spec.md): the account of a subcontractor. HTTP only; the rules are in the services.
 *   GET    /api/subcontracts                          the list, each with its account
 *   GET    /api/subcontracts/export?project=&party=&state=&q=  Excel of the list, same filters as the page
 *   GET    /api/subcontracts/options                  chantiers and subcontractors for the form
 *   POST   /api/subcontracts                          new contract
 *   GET    /api/subcontracts/{id}                     the contract page (account, lines, attachements, deductions, payments)
 *   PUT    /api/subcontracts/{id}                     change the contract
 *   DELETE /api/subcontracts/{id}?version=            remove a contract that has nothing validated nor linked
 *   PUT    /api/subcontracts/{id}/reception           record (or take back) the reception: frees the guarantee
 *   POST   /api/subcontracts/{id}/opening/preview     the account a starting position gives, before saving (T55)
 *   PUT    /api/subcontracts/{id}/opening             record or correct it
 *   DELETE /api/subcontracts/{id}/opening?version=    take it back
 *   GET    /api/subcontracts/{id}/statement.pdf       « Relevé du sous-traitant »
 *   POST   /api/subcontracts/{id}/attachments/preview?end= figures of an attachement before saving
 *   POST   /api/subcontracts/{id}/attachments         new attachement (draft)
 *   GET    /api/subcontracts/attachments/{aid}/paper.pdf   the attachement with its metres, to sign
 *   PUT    /api/subcontracts/attachments/{aid}        change a draft
 *   POST   /api/subcontracts/attachments/{aid}/validate
 *   DELETE /api/subcontracts/attachments/{aid}?version= abandon a draft
 *   GET    /api/subcontracts/{id}/candidates          documents that may be linked (« pour qui ? »)
 *   POST   /api/subcontracts/{id}/charges             link one
 *   POST   /api/subcontracts/{id}/charges/ready       link all that needs no question (T168)
 *   PUT    /api/subcontracts/charges/{cid}            decide (Déduire, Offert, À décider)
 *   DELETE /api/subcontracts/charges/{cid}?version=   unlink
 */
@RestController
@RequestMapping("/api/subcontracts")
public class SubcontractController {

    private static final String READ = "hasAuthority('PERM_SUBCONTRACT_READ')";
    private static final String WRITE = "hasAuthority('PERM_SUBCONTRACT_WRITE')";
    private static final String VALIDATE = "hasAuthority('PERM_SUBCONTRACT_VALIDATE')";
    private static final MediaType XLSX = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final SubcontractAccess access;
    private final AccountQuery accounts;
    private final ContractDetail detail;
    private final ContractService contracts;
    private final AttachmentService attachments;
    private final AttachmentPaper paper;
    private final ChargeService charges;
    private final AmendmentService amendments;
    private final OpeningService openings;

    public SubcontractController(SubcontractAccess access, AccountQuery accounts, ContractDetail detail, ContractService contracts,
                                 AttachmentService attachments, ChargeService charges, AmendmentService amendments, OpeningService openings, AttachmentPaper paper) {
        this.paper = paper;
        this.openings = openings;
        this.amendments = amendments;
        this.access = access;
        this.accounts = accounts;
        this.detail = detail;
        this.contracts = contracts;
        this.attachments = attachments;
        this.charges = charges;
    }

    public record Created(UUID id) {}

    /** When a control of the company asks for a reason (T97). */
    public record ReasonBody(String reason) {}

    public record Warnings(List<String> warnings) {}

    @GetMapping
    @PreAuthorize(READ)
    public Map<String, Object> list(Authentication auth) {
        var me = access.me(auth);
        return Map.of("rows", accounts.list(me), "canWrite", access.has(me, SubcontractAccess.WRITE));
    }

    @GetMapping("/export")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> export(@RequestParam(defaultValue = "") List<String> project, @RequestParam(defaultValue = "") List<String> party,
                                         @RequestParam(defaultValue = "") List<String> state, @RequestParam(required = false) String q, Authentication auth) {
        return file(accounts.export(access.me(auth), project, party, state, q), XLSX, "sous-traitants-" + LocalDate.now(SubcontractAccess.TUNIS) + ".xlsx");
    }

    @GetMapping("/options")
    @PreAuthorize(WRITE)
    public ContractDetail.Options options(Authentication auth) {
        return detail.options(access.me(auth));
    }

    @PostMapping
    @PreAuthorize(WRITE)
    public Created create(@RequestBody ContractService.ContractRequest body, Authentication auth) {
        return new Created(contracts.create(access.me(auth), body));
    }

    @GetMapping("/{id}")
    @PreAuthorize(READ)
    public ContractDetail.Detail read(@PathVariable UUID id, Authentication auth) {
        return detail.read(access.me(auth), id);
    }

    @PutMapping("/{id}")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> change(@PathVariable UUID id, @RequestBody ContractService.ContractRequest body, Authentication auth) {
        contracts.change(access.me(auth), id, body);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> archive(@PathVariable UUID id, @RequestParam Integer version, Authentication auth) {
        contracts.archive(access.me(auth), id, version);
        return ResponseEntity.noContent().build();
    }

    /** T431: what is said before the retention is given back without a PV. */
    @GetMapping("/{id}/reception/points")
    @PreAuthorize(VALIDATE)
    public List<tn.hydra.guard.ControlGate.Point> beforeFreeing(@PathVariable UUID id, Authentication auth) { return contracts.beforeFreeing(access.me(auth), id); }

    @PutMapping("/{id}/reception")
    @PreAuthorize(VALIDATE)
    public ResponseEntity<Void> reception(@PathVariable UUID id, @RequestBody ContractService.ReceptionRequest body, Authentication auth) {
        contracts.reception(access.me(auth), id, body);
        return ResponseEntity.noContent().build();
    }

    /**
     * ST14 / ST16: « Remis à » on a stock exit and « Pour qui ? » on a payment: the subcontractors with a contract on this chantier (names only,
     * no amount), for who moves stock or writes a payment.
     */
    @GetMapping("/on-site")
    @PreAuthorize("hasAnyAuthority('PERM_STOCK_MOVE', 'PERM_SUBCONTRACT_READ', 'PERM_CASH_DRAFT', 'PERM_CASH_SUBMIT')")
    public List<ContractDetail.Option> onSite(@RequestParam UUID projectId, Authentication auth) {
        return detail.onSite(access.me(auth), projectId);
    }

    /** ST13: an avenant moves quantities or adds lines once an attachement is validated. */
    @PostMapping("/{id}/amendments")
    @PreAuthorize(VALIDATE)
    public Created amend(@PathVariable UUID id, @RequestBody AmendmentService.AmendmentRequest body, Authentication auth) {
        return new Created(amendments.create(access.me(auth), id, body));
    }

    /** T55: the starting position of a contract already running before HYDRA. */
    @PostMapping("/{id}/opening/preview")
    @PreAuthorize(VALIDATE)
    public OpeningService.Preview previewOpening(@PathVariable UUID id, @RequestBody OpeningService.OpeningRequest body, Authentication auth) {
        return openings.preview(access.me(auth), id, body);
    }

    @PutMapping("/{id}/opening")
    @PreAuthorize(VALIDATE)
    public ResponseEntity<Void> saveOpening(@PathVariable UUID id, @RequestBody OpeningService.OpeningRequest body, Authentication auth) {
        openings.save(access.me(auth), id, body);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}/opening")
    @PreAuthorize(VALIDATE)
    public ResponseEntity<Void> removeOpening(@PathVariable UUID id, @RequestParam Integer version, Authentication auth) {
        openings.remove(access.me(auth), id, version);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/statement.pdf")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> statement(@PathVariable UUID id, Authentication auth) {
        var me = access.me(auth);
        String ref = access.header(me, id, SubcontractAccess.READ).reference();
        return file(detail.statement(me, id), MediaType.APPLICATION_PDF, StatementPdf.fileName(ref, LocalDate.now(SubcontractAccess.TUNIS)));
    }

    @PostMapping("/{id}/attachments/preview")
    @PreAuthorize(WRITE)
    public AttachmentService.Preview preview(@PathVariable UUID id, @RequestBody List<AttachmentService.Qty> body,
                                             @RequestParam(required = false) LocalDate end, Authentication auth) {
        return attachments.preview(access.me(auth), id, body, end);
    }

    @PostMapping("/{id}/attachments")
    @PreAuthorize(WRITE)
    public Created open(@PathVariable UUID id, @RequestBody AttachmentService.AttachmentRequest body, Authentication auth) {
        return new Created(attachments.open(access.me(auth), id, body));
    }

    /** T366: the attachement with its metres, to sign. */
    @GetMapping("/attachments/{aid}/paper.pdf")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> paper(@PathVariable UUID aid, Authentication auth) {
        var me = access.me(auth);
        return file(paper.pdf(me, aid), MediaType.APPLICATION_PDF, paper.fileName(me, aid));
    }

    @PutMapping("/attachments/{aid}")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> changeAttachment(@PathVariable UUID aid, @RequestBody AttachmentService.AttachmentRequest body, Authentication auth) {
        attachments.change(access.me(auth), aid, body);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/attachments/{aid}/validate")
    @PreAuthorize(VALIDATE)
    public Warnings validate(@PathVariable UUID aid, @RequestParam Integer version, @RequestBody(required = false) ReasonBody body, Authentication auth) {
        return new Warnings(attachments.validate(access.me(auth), aid, version, body == null ? null : body.reason()));
    }

    @DeleteMapping("/attachments/{aid}")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> abandon(@PathVariable UUID aid, @RequestParam Integer version, Authentication auth) {
        attachments.abandon(access.me(auth), aid, version);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{id}/candidates")
    @PreAuthorize(WRITE)
    public List<ChargeService.Candidate> candidates(@PathVariable UUID id, Authentication auth) {
        return charges.candidates(access.me(auth), id);
    }

    @PostMapping("/{id}/charges")
    @PreAuthorize(WRITE)
    public Created link(@PathVariable UUID id, @RequestBody ChargeService.LinkRequest body, Authentication auth) {
        return new Created(charges.link(access.me(auth), id, body));
    }

    @PostMapping("/{id}/charges/ready")
    @PreAuthorize(WRITE)
    public java.util.Map<String, Integer> linkReady(Authentication auth, @PathVariable UUID id) {
        return java.util.Map.of("linked", charges.linkReady(access.me(auth), id));
    }

    @PutMapping("/charges/{cid}")
    @PreAuthorize(VALIDATE)
    public ResponseEntity<Void> decide(@PathVariable UUID cid, @RequestBody ChargeService.DecideRequest body, Authentication auth) {
        charges.decide(access.me(auth), cid, body);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/charges/{cid}")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> unlink(@PathVariable UUID cid, @RequestParam Integer version, Authentication auth) {
        charges.unlink(access.me(auth), cid, version);
        return ResponseEntity.noContent().build();
    }

    private static ResponseEntity<byte[]> file(byte[] body, MediaType type, String name) {
        return ResponseEntity.ok().contentType(type)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString()).body(body);
    }
}
