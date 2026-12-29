package tn.hydra.ticket;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.answer.AnswerVoice;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.ticket.TicketService.TicketResponse;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Tickets = simple tasks / issues (title, description, status, assignee, project,
 * optional document link). They are NOT a second workflow engine.
 *
 * <p>Payments are never routed through tickets: they are submitted via
 * POST /api/cash/operations, which starts a PAYMENT_APPROVAL
 * process on subject CASH_MOVEMENT (see PaymentFacade / ProcessService).
 * There is deliberately no POST /api/tickets/{id}/request-validation endpoint:
 * the only process template today is PAYMENT_APPROVAL, which is cash-specific.
 * The nullable ticket.process_instance_id column exists only so a future
 * template could reference a process from a ticket (read-only for now).
 */
@RestController
@RequestMapping("/api/tickets")
public class TicketController {

    private final TicketService service;
    private final TicketPhotoService photoService;
    private final TicketExport export;
    private final TicketVoices voices;

    public TicketController(TicketService service, TicketPhotoService photoService, TicketExport export, TicketVoices voices) {
        this.voices = voices;
        this.export = export;
        this.service = service;
        this.photoService = photoService;
    }

    public record CreateTicketRequest(String title, String description, UUID projectId,
                                      UUID assignedToId, String priority,
                                      LocalDate startAt, LocalDate dueAt,
                                      UUID documentId,
                                      String type, String category, String origin,
                                      String locationText, UUID ouvrageId, UUID responsiblePartyId,
                                      Boolean isPrivate, UUID id) {}

    public record UpdateTicketRequest(String title, String description, UUID projectId,
                                      UUID assignedToId, String priority,
                                      LocalDate startAt, LocalDate dueAt,
                                      UUID documentId) {}

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_TICKET_READ')")
    public List<TicketResponse> list(Authentication auth,
                                     @RequestParam(required = false) UUID projectId,
                                     @RequestParam(required = false) UUID assignedTo,
                                     @RequestParam(required = false) String status,
                                     @RequestParam(required = false) String priority,
                                     @RequestParam(required = false) String type,
                                     @RequestParam(required = false) Boolean mine) {
        return service.list(auth, projectId, assignedTo, status, priority, mine, type);
    }

    /**
     * Reference catalogue: the four signalement types with French labels, icons,
     * colours, default delays, après-photo requirement, ordered categories and
     * the statuses valid per type. The frontend reads labels only from here.
     */
    @GetMapping("/catalog")
    @PreAuthorize("isAuthenticated()")
    public List<TicketService.CatalogType> catalog() {
        return service.catalog();
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_TICKET_READ')")
    public ResponseEntity<TicketResponse> get(@PathVariable UUID id, Authentication auth) {
        TicketResponse t = service.get(auth, id);
        if (t == null) throw new ResourceNotFoundException("TICKET_NOT_FOUND", "Ticket introuvable");
        return ResponseEntity.ok(t);
    }

    @PostMapping
    @PreAuthorize("hasAuthority('PERM_TICKET_WRITE')")
    public TicketResponse create(@RequestBody CreateTicketRequest body, Authentication auth) {
        return service.create(auth, body.title(), body.description(), body.projectId(),
                body.assignedToId(), body.priority(), body.startAt(), body.dueAt(), body.documentId(),
                body.type(), body.category(), body.origin(),
                body.locationText(), body.ouvrageId(), body.responsiblePartyId(),
                Boolean.TRUE.equals(body.isPrivate()));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_TICKET_WRITE')")
    public ResponseEntity<TicketResponse> update(@PathVariable UUID id,
                                                 @RequestBody UpdateTicketRequest body,
                                                 Authentication auth) {
        TicketResponse t = service.update(auth, id, body.title(), body.description(),
                body.projectId(), body.assignedToId(), body.priority(),
                body.startAt(), body.dueAt(), body.documentId());
        if (t == null) throw new ResourceNotFoundException("TICKET_NOT_FOUND", "Ticket introuvable");
        return ResponseEntity.ok(t);
    }

    // Status flow: DRAFT → IN_REVIEW → APPROVED → IFC → AS_BUILT (workflow).
    // Moves a ticket to the given status if the transition is allowed.
    @PostMapping("/{id}/status")
    @PreAuthorize("hasAuthority('PERM_TICKET_WRITE')")
    public ResponseEntity<?> setStatus(@PathVariable UUID id,
                                       @RequestParam String status,
                                       Authentication auth) {
        service.assertVisaForSetStatus(auth, id);
        return ResponseEntity.ok(service.setStatus(auth, id, status));
    }

    /** T336, « Confier à… »: the people who may have this ticket. Giving it is PUT /{id} with assignedToId. */
    @GetMapping("/{id}/people")
    @PreAuthorize("hasAuthority('PERM_TICKET_WRITE')")
    public List<TicketAccess.Taker> people(@PathVariable UUID id, Authentication auth) { return service.takers(auth, id); }

    /** Allowed next statuses for the current status (empty when terminal). */
    @GetMapping("/{id}/transitions")
    @PreAuthorize("hasAuthority('PERM_TICKET_READ')")
    public List<String> transitions(@PathVariable UUID id, Authentication auth) {
        return service.availableTransitions(auth, id);
    }

    /**
     * Close a ticket from any non-terminal status (sets the terminal status +
     * resolved_at/resolved_by). Simple task semantics — no process is started,
     * no cash side effect. Closing twice returns 409 ALREADY_CLOSED.
     */
    @PostMapping("/{id}/close")
    @PreAuthorize("hasAuthority('PERM_TICKET_WRITE')")
    public TicketResponse close(@PathVariable UUID id, Authentication auth) {
        service.assertVisaForSetStatus(auth, id);
        return service.close(auth, id);
    }

    // ── linked documents ──────────────────────────────────────────────
    @GetMapping("/{id}/documents")
    @PreAuthorize("hasAuthority('PERM_TICKET_READ')")
    public List<Map<String, Object>> documents(@PathVariable UUID id, Authentication auth) {
        return service.documentsOf(auth, id);
    }

    // ── photos: create a signalement with photos, then add / list / delete ──

    /**
     * Create a ticket and attach 0..10 BEFORE photos in one transaction. The
     * "ticket" part is the same JSON as POST /api/tickets; the "photos" parts
     * are image files. If one photo fails, no ticket is created.
     */
    @PostMapping("/with-photos")
    @PreAuthorize("hasAuthority('PERM_TICKET_WRITE')")
    public TicketResponse createWithPhotos(@RequestPart("ticket") CreateTicketRequest ticket,
                                           @RequestPart(value = "photos", required = false) List<MultipartFile> photoFiles,
                                           Authentication auth) {
        return photoService.createWithPhotos(auth, ticket.id(), ticket.title(), ticket.description(), ticket.projectId(),
                ticket.assignedToId(), ticket.priority(), ticket.startAt(), ticket.dueAt(), ticket.documentId(),
                ticket.type(), ticket.category(), ticket.origin(),
                ticket.locationText(), ticket.ouvrageId(), ticket.responsiblePartyId(),
                Boolean.TRUE.equals(ticket.isPrivate()), photoFiles);
    }

    @PostMapping("/{id}/photos")
    @PreAuthorize("hasAuthority('PERM_TICKET_WRITE')")
    public TicketPhotoService.PhotoResponse addPhoto(@PathVariable UUID id,
                                                     @RequestParam("file") MultipartFile file,
                                                     @RequestParam(value = "phase", required = false) String phase,
                                                     Authentication auth) {
        return photoService.addPhoto(auth, id, file, phase);
    }

    @GetMapping("/{id}/photos")
    @PreAuthorize("hasAuthority('PERM_TICKET_READ')")
    public List<TicketPhotoService.PhotoResponse> listPhotos(@PathVariable UUID id, Authentication auth) {
        return voices.with(auth, id, photoService.listPhotos(auth, id));
    }

    /** T363: seen by who reads the ticket. */
    @GetMapping("/{id}/photos/{attachmentId}")
    @PreAuthorize("hasAuthority('PERM_TICKET_READ')")
    public ResponseEntity<org.springframework.core.io.Resource> photo(@PathVariable UUID id, @PathVariable UUID attachmentId, Authentication auth) {
        tn.hydra.document.service.DownloadFile f = photoService.read(auth, id, attachmentId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(f.contentType())).cacheControl(org.springframework.http.CacheControl.noStore()).header("Content-Disposition", "inline").body(f.resource());
    }

    /** T276: the voice left on the map. */
    @GetMapping("/{id}/voice")
    @PreAuthorize("hasAuthority('PERM_TICKET_READ')")
    public ResponseEntity<byte[]> voice(@PathVariable UUID id, Authentication auth) {
        AnswerVoice.Sound s = voices.sound(auth, id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(s.contentType())).body(s.content());
    }

    /** Said by the page when the person presses « lire », not by the download. */
    @PostMapping("/{id}/heard")
    @PreAuthorize("hasAuthority('PERM_TICKET_READ')")
    @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
    public void heard(@PathVariable UUID id, Authentication auth) { voices.heard(auth, List.of(id)); }

    @DeleteMapping("/{id}/photos/{attachmentId}")
    @PreAuthorize("hasAuthority('PERM_TICKET_WRITE')")
    public ResponseEntity<Void> deletePhoto(@PathVariable UUID id, @PathVariable UUID attachmentId,
                                            Authentication auth) {
        photoService.deletePhoto(auth, id, attachmentId);
        return ResponseEntity.noContent().build();
    }

    // ── deliverable files (TACHE) ───────────────────────────────────────

    /** Attach a produced document to a TACHE (phase DELIVERABLE, filed by category). */
    @PostMapping("/{id}/files")
    @PreAuthorize("hasAuthority('PERM_TICKET_WRITE')")
    public TicketPhotoService.PhotoResponse addFile(@PathVariable UUID id,
                                                     @RequestParam("file") MultipartFile file,
                                                     Authentication auth) {
        return photoService.addDeliverable(auth, id, file);
    }

    // ── search + summary ──

    @GetMapping("/search")
    @PreAuthorize("hasAuthority('PERM_TICKET_READ')")
    public TicketService.TicketSearchPage search(Authentication auth,
                                                 @RequestParam(required = false) UUID projectId,
                                                 @RequestParam(required = false) String type,
                                                 @RequestParam(required = false) String status,
                                                 @RequestParam(required = false) Boolean mine,
                                                 @RequestParam(required = false) Boolean overdue,
                                                 @RequestParam(required = false) String q,
                                                 @RequestParam(required = false, defaultValue = "0") int page,
                                                 @RequestParam(required = false, defaultValue = "20") int size) {
        return service.search(auth, projectId, type, status, mine, overdue, q, page, size);
    }

    /** T203: the filtered list, every page of it. */
    @GetMapping("/search/export")
    @PreAuthorize("hasAuthority('PERM_TICKET_READ')")
    public ResponseEntity<byte[]> export(Authentication auth, @RequestParam(required = false) UUID projectId, @RequestParam(required = false) String type, @RequestParam(required = false) String status,
                                         @RequestParam(required = false) Boolean mine, @RequestParam(required = false) Boolean overdue, @RequestParam(required = false) String q) {
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"signalements.xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")).body(export.write(auth, projectId, type, status, mine, overdue, q));
    }

    @GetMapping("/summary")
    @PreAuthorize("hasAuthority('PERM_TICKET_READ')")
    public TicketService.TicketSummary summary(Authentication auth,
                                               @RequestParam(required = false) UUID projectId) {
        return service.summary(auth, projectId);
    }

    // ── signalement actions (PROBLEME / RESERVE / DEMANDE) + timeline ──

    public record ResolveBody(String note) {}
    public record ReopenBody(String comment) {}
    public record CancelBody(String reason) {}
    public record CommentBody(String body) {}

    @PostMapping("/{id}/start")
    @PreAuthorize("hasAuthority('PERM_TICKET_WRITE')")
    public TicketResponse start(@PathVariable UUID id, Authentication auth) {
        return service.start(auth, id);
    }

    @PostMapping("/{id}/resolve")
    @PreAuthorize("hasAuthority('PERM_TICKET_WRITE')")
    public TicketResponse resolve(@PathVariable UUID id, @RequestBody ResolveBody body, Authentication auth) {
        return service.resolve(auth, id, body == null ? null : body.note());
    }

    @PostMapping("/{id}/verify")
    @PreAuthorize("hasAuthority('PERM_TICKET_WRITE')")
    public TicketResponse verify(@PathVariable UUID id, Authentication auth) {
        return service.verify(auth, id);
    }

    @PostMapping("/{id}/reopen")
    @PreAuthorize("hasAuthority('PERM_TICKET_WRITE')")
    public TicketResponse reopen(@PathVariable UUID id, @RequestBody ReopenBody body, Authentication auth) {
        return service.reopen(auth, id, body == null ? null : body.comment());
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('PERM_TICKET_WRITE')")
    public TicketResponse cancel(@PathVariable UUID id, @RequestBody CancelBody body, Authentication auth) {
        return service.cancel(auth, id, body == null ? null : body.reason());
    }

    /** Action codes the current user may do now (buttons the frontend shows). */
    @GetMapping("/{id}/actions")
    @PreAuthorize("hasAuthority('PERM_TICKET_READ')")
    public List<String> actions(@PathVariable UUID id, Authentication auth) {
        return service.actions(auth, id);
    }

    @PostMapping("/{id}/comments")
    @PreAuthorize("hasAuthority('PERM_TICKET_READ')")
    public TicketService.CommentResponse addComment(@PathVariable UUID id, @RequestBody CommentBody body, Authentication auth) {
        return service.addComment(auth, id, body == null ? null : body.body());
    }

    @GetMapping("/{id}/timeline")
    @PreAuthorize("hasAuthority('PERM_TICKET_READ')")
    public List<TicketService.TimelineEntry> timeline(@PathVariable UUID id, Authentication auth) {
        return service.timeline(auth, id);
    }
}
