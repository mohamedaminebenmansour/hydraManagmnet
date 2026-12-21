package tn.hydra.cash.batch;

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
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * T25 (docs/modules/cash/caisse-chantier.md §5): relevés de caisse and open advances.
 *   GET    /api/cash/batches                       boxes with waiting tickets, relevés, sentence
 *   GET    /api/cash/batches/export                Excel of the filtered relevés
 *   POST   /api/cash/batches                       new relevé (box or person); an open one is returned
 *   GET    /api/cash/batches/{id}                  one relevé, its lines and its checks
 *   POST   /api/cash/batches/{id}/lines            a ticket typed from paper
 *   PUT    /api/cash/batches/{id}/lines/{line}     retained or not, amount, nature, reason
 *   DELETE /api/cash/batches/{id}/lines/{line}     remove a ticket
 *   POST   /api/cash/batches/{id}/collect          bring the waiting tickets of the terrain
 *   POST   /api/cash/batches/{id}/files            photos of the tickets
 *   DELETE /api/cash/batches/{id}/files/{doc}      take a photo out
 *   POST   /api/cash/batches/{id}/validate         validate (and send the refill when asked)
 *   POST   /api/cash/batches/{id}/refill           send the refill that waits
 *   POST   /api/cash/batches/{id}/cancel           abandon a draft
 *   GET    /api/cash/advances[/export|/{partyId}]  open advances per person
 */
@RestController
@RequestMapping("/api/cash")
public class BatchController {

    private static final String READ = "hasAuthority('PERM_CASH_READ')";
    private static final String DRAFT = "hasAuthority('PERM_CASH_DRAFT')";
    private static final String POST = "hasAuthority('PERM_CASH_POST')";
    private static final MediaType XLSX = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    /** sendNow: try to send the refill at once, in its own transaction (a refused sending leaves the relevé validated and says why). */
    public record ValidateBody(Boolean refill, UUID fromPotId, Boolean sendNow) {}

    public record Sent(String refillState) {}

    private final BatchQuery query;
    private final BatchService batches;
    private final BatchValidation validation;
    private final AdvanceQuery advances;

    public BatchController(BatchQuery query, BatchService batches, BatchValidation validation, AdvanceQuery advances) {
        this.query = query;
        this.batches = batches;
        this.validation = validation;
        this.advances = advances;
    }

    @GetMapping("/batches")
    @PreAuthorize(READ)
    public BatchQuery.Page list(@RequestParam(required = false) String status, @RequestParam(required = false) String kind,
                                @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page,
                                @RequestParam(defaultValue = "25") int size, Authentication auth) {
        return query.list(auth, new BatchQuery.Filter(status, kind, q), page, Math.min(Math.max(size, 1), 200));
    }

    @GetMapping("/batches/export")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> export(@RequestParam(required = false) String status, @RequestParam(required = false) String kind,
                                         @RequestParam(required = false) String q, Authentication auth) {
        return excel("releves-de-caisse.xlsx", query.export(auth, new BatchQuery.Filter(status, kind, q)));
    }

    @PostMapping("/batches")
    @PreAuthorize(READ + " and " + DRAFT)
    public BatchService.Created create(@RequestBody BatchService.Create body, Authentication auth) {
        return batches.create(auth, body);
    }

    @GetMapping("/batches/{id}")
    @PreAuthorize(READ)
    public BatchQuery.Detail detail(@PathVariable UUID id, Authentication auth) {
        return query.detail(auth, id);
    }

    @PostMapping("/batches/{id}/lines")
    @PreAuthorize(READ + " and " + DRAFT)
    public BatchQuery.Detail addLine(@PathVariable UUID id, @RequestBody BatchService.NewLine body, Authentication auth) {
        return batches.addLine(auth, id, body);
    }

    @PutMapping("/batches/{id}/lines/{line}")
    @PreAuthorize(READ + " and " + DRAFT)
    public BatchQuery.Detail change(@PathVariable UUID id, @PathVariable UUID line, @RequestBody BatchService.Change body, Authentication auth) {
        return batches.change(auth, id, line, body);
    }

    @DeleteMapping("/batches/{id}/lines/{line}")
    @PreAuthorize(READ + " and " + DRAFT)
    public BatchQuery.Detail remove(@PathVariable UUID id, @PathVariable UUID line, Authentication auth) {
        return batches.remove(auth, id, line);
    }

    @PostMapping("/batches/{id}/collect")
    @PreAuthorize(READ + " and " + DRAFT)
    public BatchQuery.Detail collect(@PathVariable UUID id, Authentication auth) {
        batches.collect(auth, id);
        return query.detail(auth, id);
    }

    @PostMapping(value = "/batches/{id}/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(READ + " and " + DRAFT)
    public BatchQuery.Detail addFiles(@PathVariable UUID id, @RequestPart(value = "files", required = false) List<MultipartFile> files,
                                      Authentication auth) {
        return batches.addFiles(auth, id, files);
    }

    @DeleteMapping("/batches/{id}/files/{documentId}")
    @PreAuthorize(READ + " and " + DRAFT)
    public BatchQuery.Detail removeFile(@PathVariable UUID id, @PathVariable UUID documentId, Authentication auth) {
        return batches.removeFile(auth, id, documentId);
    }

    @PostMapping("/batches/{id}/validate")
    @PreAuthorize(READ + " and " + POST)
    public BatchValidation.Result validate(@PathVariable UUID id, @RequestBody(required = false) ValidateBody body, Authentication auth) {
        BatchValidation.Result r = validation.validate(auth, id, body == null ? null : new BatchValidation.Validate(body.refill(), body.fromPotId()));
        if (r.refillMovementId() == null || body == null || !Boolean.TRUE.equals(body.sendNow())) return r;
        List<String> warnings = new ArrayList<>(r.warnings());
        String state = r.refillState();
        try {
            state = validation.sendRefill(auth, id);
        } catch (BusinessRuleException | BadRequestException e) {
            warnings.add("Relevé validé. La recharge attend : " + e.getMessage());
        }
        return new BatchValidation.Result(r.id(), r.number(), r.payments(), r.retained(), r.refillMovementId(), state, warnings);
    }

    @PostMapping("/batches/{id}/refill")
    @PreAuthorize(READ + " and " + POST)
    public Sent refill(@PathVariable UUID id, Authentication auth) {
        return new Sent(validation.sendRefill(auth, id));
    }

    @PostMapping("/batches/{id}/cancel")
    @PreAuthorize(READ + " and " + DRAFT)
    public ResponseEntity<Void> cancel(@PathVariable UUID id, Authentication auth) {
        batches.cancel(auth, id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/advances")
    @PreAuthorize(READ)
    public AdvanceQuery.Page advances(@RequestParam(required = false) String state, @RequestParam(required = false) String q,
                                      @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size, Authentication auth) {
        return advances.list(auth, state, q, page, Math.min(Math.max(size, 1), 200));
    }

    @GetMapping("/advances/export")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> exportAdvances(@RequestParam(required = false) String state, @RequestParam(required = false) String q,
                                                 Authentication auth) {
        return excel("avances-ouvertes.xlsx", advances.export(auth, state, q));
    }

    @GetMapping("/advances/{partyId}")
    @PreAuthorize(READ)
    public AdvanceQuery.One advance(@PathVariable UUID partyId, Authentication auth) {
        return advances.one(auth, partyId);
    }

    private static ResponseEntity<byte[]> excel(String name, byte[] body) {
        return ResponseEntity.ok().contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString()).body(body);
    }
}
