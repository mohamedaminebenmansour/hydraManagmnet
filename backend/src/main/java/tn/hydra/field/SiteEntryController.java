package tn.hydra.field;

import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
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
 *   GET  /api/field-entries/projects                                    chantiers where I may add one
 *   POST /api/field-entries                                             multipart: entry (JSON) + files; FIELD_CREATE
 *   GET  /api/field-entries/{id}, /{id}/media/{mediaId}, /{id}/options  options: choices of the decision form
 *   POST /api/field-entries/{id}/accept | /refuse                       FIELD_CHECK, once
 */
@RestController
@RequestMapping("/api/field-entries")
public class SiteEntryController {

    private static final String READ = "hasAnyAuthority('PERM_FIELD_CREATE', 'PERM_FIELD_CHECK')";

    private final SiteEntryQuery query;
    private final SiteEntryService service;
    private final AnswerVoice voices;

    public SiteEntryController(SiteEntryQuery query, SiteEntryService service, AnswerVoice voices) {
        this.voices = voices;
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

    @GetMapping("/projects")
    @PreAuthorize("hasAuthority('PERM_FIELD_CREATE')")
    public List<SiteEntryQuery.Choice> projects(Authentication auth) {
        return query.carriers(query.me(auth));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('PERM_FIELD_CREATE')")
    public ResponseEntity<SiteEntryQuery.Detail> create(@RequestPart("entry") SiteEntryService.NewEntry entry,
                                                        @RequestPart(value = "files", required = false) List<MultipartFile> files,
                                                        Authentication auth) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.create(auth, entry, files));
    }

    @GetMapping("/{id}")
    @PreAuthorize(READ)
    public SiteEntryQuery.Detail detail(@PathVariable UUID id, Authentication auth) {
        return query.detail(query.me(auth), id);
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

    /** D249: what the company's checks say before « Accepter ». Writes nothing. */
    @PostMapping("/{id}/check")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    public List<ControlGate.Point> check(@PathVariable UUID id, @RequestBody SiteEntryService.Accept body, Authentication auth) {
        return service.check(auth, id, body);
    }

    @PostMapping("/{id}/refuse")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    public SiteEntryQuery.Detail refuse(@PathVariable UUID id, @RequestBody Refusal body,
                                        Authentication auth) {
        return service.refuse(auth, id, body);
    }
}
