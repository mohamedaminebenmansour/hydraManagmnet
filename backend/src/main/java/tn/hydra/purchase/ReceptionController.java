package tn.hydra.purchase;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.purchase.delivery.DeliveryTruth;
import tn.hydra.purchase.delivery.SurplusDecision;
import tn.hydra.purchase.delivery.TrueDelivery;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * T74: the list « Réceptions », its Excel file, and the deliveries that should have arrived. T143: POST writes a delivery as it happened (paper, counted, refused, who signed),
 * /{id} says it again, /confirm and /claimed close it. BonLivraisonController keeps the draft lines, the cancellation and the first form of a reception.
 */
@RestController
@RequestMapping("/api/receptions")
public class ReceptionController {

    private static final MediaType XLSX = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final ReceptionQuery receptions;

    private final TrueDelivery deliveries;
    private final DeliveryTruth truth;
    private final SurplusDecision surplus;

    public ReceptionController(ReceptionQuery receptions, TrueDelivery deliveries, DeliveryTruth truth, SurplusDecision surplus) {
        this.surplus = surplus;
        this.receptions = receptions;
        this.deliveries = deliveries;
        this.truth = truth;
    }

    /** T143: the delivery as it happened, with the photo of its paper. draft in the body: kept, nothing enters the stock. */
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('PERM_STOCK_MOVE')")
    public Received receive(Authentication auth, @RequestPart("delivery") TrueDelivery.NewDelivery delivery, @RequestPart(value = "paper", required = false) MultipartFile paper) {
        return new Received(deliveries.receive(auth, delivery, paper));
    }

    public record Received(UUID id) {}

    public record Claim(String note) {}

    @GetMapping("/start")
    @PreAuthorize("hasAuthority('PERM_STOCK_MOVE')")
    public DeliveryTruth.Start start(Authentication auth, @RequestParam UUID projectId) { return truth.start(auth, projectId); }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_STOCK_VIEW')")
    public DeliveryTruth.Truth read(Authentication auth, @PathVariable UUID id) {
        return truth.read(auth, id);
    }

    @PostMapping("/{id}/confirm")
    @PreAuthorize("hasAuthority('PERM_STOCK_CONFIRM')")
    public DeliveryTruth.Truth confirm(Authentication auth, @PathVariable UUID id) {
        truth.confirm(auth, id);
        return read(auth, id);
    }

    @PostMapping("/{id}/claimed")
    @PreAuthorize("hasAuthority('PERM_PURCHASE_WRITE')")
    public DeliveryTruth.Truth claimed(Authentication auth, @PathVariable UUID id, @RequestBody(required = false) Claim claim) {
        truth.claimed(auth, id, claim == null ? null : claim.note());
        return read(auth, id);
    }

    /** T316: the buyer keeps what came above the order, or gives it back. */
    @PostMapping("/lines/{line}/surplus")
    @PreAuthorize("hasAuthority('PERM_PURCHASE_WRITE')")
    public DeliveryTruth.Truth decide(Authentication auth, @PathVariable UUID line, @RequestBody SurplusDecision.Decision decision) {
        return read(auth, surplus.decide(auth, line, decision));
    }

    @PostMapping("/lines/{line}/gone")
    @PreAuthorize("hasAuthority('PERM_STOCK_MOVE')")
    public DeliveryTruth.Truth gone(Authentication auth, @PathVariable UUID line) { return read(auth, surplus.gone(auth, line)); }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_STOCK_VIEW')")
    public ReceptionQuery.Page list(Authentication auth, @RequestParam(required = false) String q, @RequestParam(required = false) String status,
                                    @RequestParam(required = false) UUID projectId, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String todo,
                                    @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return receptions.list(auth, new ReceptionQuery.Filter(q, status, projectId, from, to, todo), page, size);
    }

    @GetMapping("/export")
    @PreAuthorize("hasAuthority('PERM_STOCK_VIEW')")
    public ResponseEntity<byte[]> export(Authentication auth, @RequestParam(required = false) String q, @RequestParam(required = false) String status,
                                         @RequestParam(required = false) UUID projectId, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String todo) {
        return ResponseEntity.ok().contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("receptions.xlsx").build().toString())
                .body(receptions.export(auth, new ReceptionQuery.Filter(q, status, projectId, from, to, todo)));
    }

    @GetMapping("/expected")
    @PreAuthorize("hasAuthority('PERM_STOCK_MOVE')")
    public ReceptionQuery.Waiting expected(Authentication auth) {
        return receptions.expected(auth);
    }

    @GetMapping("/orders")
    @PreAuthorize("hasAuthority('PERM_STOCK_MOVE')")
    public List<ReceptionQuery.ToReceive> orders(Authentication auth, @RequestParam UUID projectId) {
        return receptions.toReceive(auth, projectId);
    }

    @GetMapping("/left")
    @PreAuthorize("hasAuthority('PERM_STOCK_MOVE')")
    public List<ReceptionQuery.Left> left(Authentication auth, @RequestParam UUID orderId) {
        return receptions.left(auth, orderId);
    }
}
