package tn.hydra.field;

import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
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
import tn.hydra.proof.ProofSheet;
import tn.hydra.answer.AnswerVoice;
import tn.hydra.answer.Refusal;
import tn.hydra.guard.ControlGate;
import tn.hydra.document.service.DownloadFile;

import tn.hydra.user.AppUser;
import java.util.List;
import java.util.UUID;

/**
 * V1.8 (D148) « Saisies de terrain ».
 *   GET  /api/field-entries(/export)?projectId&status&kind&source&q     my entries; with FIELD_CHECK, those of my chantiers
 *   GET  /api/field-entries/projects?paper=                             chantiers where I may add one, or hand in a paper
 *   GET  /api/field-entries/amount?projectId&amount                     T338: « Vouliez-vous dire 20 TND ? »; FIELD_CREATE
 *   GET  /api/field-entries/work-checker?projectId                      T315: who checks the work of this chantier; PROJECT_READ
 *   POST /api/field-entries                                             multipart: entry (JSON) + files; FIELD_CREATE, or PAPER_SEND for a paper
 *   POST /api/field-entries/{id}/paper-kind                             T148: the paper is something else; FIELD_CHECK
 *   GET  /api/field-entries/of-invoice/{factureId}                      T148: the papers an invoice comes from; INVOICE_READ
 *   GET  /api/field-entries/{id}, /{id}/media/{mediaId}, /{id}/options  options: choices of the decision form
 *   GET  /api/field-entries/{id}/papers                                 T287: the attachement and the décompte that hold it
 *   POST /api/field-entries/{id}/accept | /refuse                       FIELD_CHECK, once
 *   POST /api/field-entries/{id}/cancel                                 T292: an accepted quantity counts no more; FIELD_CHECK, with a reason
 */
@RestController
@RequestMapping("/api/field-entries")
public class SiteEntryController {

    private static final String READ = "hasAnyAuthority('PERM_FIELD_CREATE', 'PERM_FIELD_CHECK', 'PERM_PAPER_SEND')";
    private static final String SEND = "hasAnyAuthority('PERM_FIELD_CREATE', 'PERM_PAPER_SEND')";

    private final SiteEntryQuery query;
    private final SiteEntryService service;
    private final AnswerVoice voices;
    private final PaperBecomes papers;
    private final ProofSheet proofs;
    private final EntryCancel cancel;

    public SiteEntryController(SiteEntryQuery query, SiteEntryService service, AnswerVoice voices, PaperBecomes papers, ProofSheet proofs, EntryCancel cancel) {
        this.cancel = cancel;
        this.proofs = proofs;
        this.voices = voices;
        this.papers = papers;
        this.query = query;
        this.service = service;
    }

    @GetMapping
    @PreAuthorize(READ)
    public SiteEntryQuery.EntryPage list(
            @RequestParam(required = false) UUID projectId, @RequestParam(required = false) String status,
            @RequestParam(required = false) String kind, @RequestParam(required = false) String source,
            @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return query.list(query.me(auth), new SiteEntryQuery.Filter(projectId, status, kind, source, q), page, size);
    }

    @GetMapping("/export")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> export(
            @RequestParam(required = false) UUID projectId, @RequestParam(required = false) String status,
            @RequestParam(required = false) String kind, @RequestParam(required = false) String source,
            @RequestParam(required = false) String q, Authentication auth) {
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"saisies-terrain.xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(query.export(query.me(auth), new SiteEntryQuery.Filter(projectId, status, kind, source, q)));
    }

    /** T338: what is odd in this amount, before it is sent. */
    @GetMapping("/amount")
    @PreAuthorize("hasAuthority('PERM_FIELD_CREATE')")
    public List<ControlGate.Point> amount(@RequestParam UUID projectId, @RequestParam java.math.BigDecimal amount, Authentication auth) { return service.typed(auth, projectId, amount); }

    /** T315: the one person who checks the work of this chantier. */
    @GetMapping("/work-checker")
    @PreAuthorize("hasAuthority('PERM_PROJECT_READ')")
    public SiteEntryQuery.Checker checker(@RequestParam UUID projectId, Authentication auth) { return query.checker(query.me(auth), projectId); }

    @GetMapping("/projects")
    @PreAuthorize(SEND)
    public List<SiteEntryQuery.Choice> projects(@RequestParam(defaultValue = "false") boolean paper, Authentication auth) {
        AppUser me = query.me(auth);
        return paper ? query.paperSites(me) : may(auth, "PERM_FIELD_CREATE") ? query.carriers(me) : List.of();
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(SEND)
    public ResponseEntity<SiteEntryQuery.Detail> create(@RequestPart("entry") SiteEntryService.NewEntry entry,
                                                        @RequestPart(value = "files", required = false) List<MultipartFile> files,
                                                        Authentication auth) {
        if (!may(auth, entry != null && "PAPER".equals(entry.kind()) ? "PERM_PAPER_SEND" : "PERM_FIELD_CREATE")) throw new AccessDeniedException("Kind of entry not allowed");
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(auth, entry, files));
    }

    @GetMapping("/{id}")
    @PreAuthorize(READ)
    public SiteEntryQuery.Detail detail(@PathVariable UUID id, Authentication auth) {
        return query.detail(query.me(auth), id);
    }

    @GetMapping("/{id}/papers")
    @PreAuthorize(READ)
    public List<ProofSheet.In> heldBy(@PathVariable UUID id, Authentication auth) {
        AppUser me = query.me(auth);
        query.requireVisible(me, id);
        return proofs.papersOf(me, id);
    }

    @GetMapping("/{id}/media/{mediaId}")
    @PreAuthorize(READ)
    public ResponseEntity<Resource> media(@PathVariable UUID id, @PathVariable UUID mediaId, Authentication auth) {
        DownloadFile f = query.media(query.me(auth), id, mediaId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(f.contentType()))
                .cacheControl(CacheControl.noStore()).header("Content-Disposition", "inline").body(f.resource());
    }

    /** T141: what the office said with its voice when it refused. */
    @GetMapping("/{id}/answer-voice")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> answerVoice(@PathVariable UUID id, Authentication auth) {
        AppUser me = query.me(auth);
        query.requireVisible(me, id);
        AnswerVoice.Sound s = voices.read(me.getOrgId(), id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(s.contentType())).cacheControl(CacheControl.noStore()).body(s.content());
    }

    @GetMapping("/{id}/options")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    public SiteEntryQuery.Options options(@PathVariable UUID id, Authentication auth) {
        return query.options(query.me(auth), id);
    }

    @PostMapping("/{id}/accept")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    public SiteEntryQuery.Detail accept(@PathVariable UUID id, @RequestBody(required = false) SiteEntryService.Accept body,
                                        Authentication auth) {
        return service.accept(auth, id, body);
    }

    public record PaperKind(String kind) {}

    @PostMapping("/{id}/paper-kind")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    public ResponseEntity<Void> paperKind(@PathVariable UUID id, @RequestBody PaperKind body, Authentication auth) {
        service.changePaper(auth, id, body.kind());
        return ResponseEntity.noContent().build();
    }

    /** T148: « Venu du papier déposé par … » on the page of the invoice. */
    @GetMapping("/of-invoice/{factureId}")
    @PreAuthorize("hasAuthority('PERM_INVOICE_READ')")
    public List<PaperBecomes.Origin> ofInvoice(@PathVariable UUID factureId, Authentication auth) {
        return papers.of(auth, factureId);
    }

    private static boolean may(Authentication auth, String right) {
        return auth.getAuthorities().stream().anyMatch(a -> right.equals(a.getAuthority()));
    }

    /** D249: what the company's checks say before « Accepter ». Writes nothing. */
    @PostMapping("/{id}/check")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    public List<ControlGate.Point> check(@PathVariable UUID id, @RequestBody SiteEntryService.Accept body, Authentication auth) {
        return service.check(auth, id, body);
    }

    public record Cancel(String reason) {}

    /** T292: « Annuler cette quantité ». Answers the cancellation, a new entry. */
    @PostMapping("/{id}/cancel")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    public SiteEntryQuery.Detail cancel(@PathVariable UUID id, @RequestBody Cancel body, Authentication auth) {
        return cancel.cancel(auth, id, body.reason());
    }

    @PostMapping("/{id}/refuse")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    public SiteEntryQuery.Detail refuse(@PathVariable UUID id, @RequestBody Refusal body,
                                        Authentication auth) {
        return service.refuse(auth, id, body);
    }
}
