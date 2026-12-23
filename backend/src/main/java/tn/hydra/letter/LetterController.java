package tn.hydra.letter;

import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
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
import tn.hydra.common.PageResponse;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.market.MarketAccess;
import tn.hydra.user.AppUser;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T95 « Courriers ». HTTP only.
 *   GET  /api/letters(/export)?project&state&direction&q&page&size, /options, /{id}, /{id}/pdf, /{id}/files/{fileId}    who reads the register
 *   POST /api/letters/prepare, POST /api/letters, PUT /{id}, POST /{id}/issue|stamp|close|cancel, /{id}/files           who writes letters
 *   PUT  /api/letters/settings, POST /models, PUT /models/{id}                                                          who changes the rules of the company
 */
@RestController
@RequestMapping("/api/letters")
public class LetterController {

    private static final String READ = "hasAuthority('PERM_LETTER_READ')";
    private static final String WRITE = "hasAuthority('PERM_LETTER_WRITE')";
    private static final String RULES = "hasAuthority('PERM_ORG_SETTINGS')";

    private final MarketAccess people;
    private final LetterQuery query;
    private final LetterDraft drafts;
    private final LetterService service;
    private final LetterModels models;
    private final LetterSettings settings;
    private final LetterPdf pdf;

    public LetterController(MarketAccess people, LetterQuery query, LetterDraft drafts, LetterService service, LetterModels models, LetterSettings settings, LetterPdf pdf) {
        this.people = people;
        this.query = query;
        this.drafts = drafts;
        this.service = service;
        this.models = models;
        this.settings = settings;
        this.pdf = pdf;
    }

    /** projects: where this person may write a letter. */
    public record Options(List<LetterQuery.Choice> projects, List<LetterModels.Model> models, LetterSettings.Settings settings) {}

    @GetMapping
    @PreAuthorize(READ)
    public PageResponse<LetterQuery.Row> list(@RequestParam(defaultValue = "") List<String> project, @RequestParam(defaultValue = "") List<String> state, @RequestParam(defaultValue = "") List<String> direction,
                                              @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return query.page(people.me(auth), new LetterQuery.Filter(project, state, direction, q), page, size);
    }

    @GetMapping("/export")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> export(@RequestParam(defaultValue = "") List<String> project, @RequestParam(defaultValue = "") List<String> state, @RequestParam(defaultValue = "") List<String> direction,
                                         @RequestParam(required = false) String q, Authentication auth) {
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"courriers-" + LetterWords.today() + ".xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(query.export(people.me(auth), new LetterQuery.Filter(project, state, direction, q)));
    }

    @GetMapping("/options")
    @PreAuthorize("hasAnyAuthority('PERM_LETTER_READ', 'PERM_ORG_SETTINGS')")
    public Options options(Authentication auth) {
        AppUser me = people.me(auth);
        return new Options(query.projects(me), models.of(me.getOrgId()), settings.of(me.getOrgId()));
    }

    @GetMapping("/{id}")
    @PreAuthorize(READ)
    public LetterQuery.Row one(@PathVariable UUID id, Authentication auth) {
        return query.one(people.me(auth), id);
    }

    @GetMapping("/{id}/pdf")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> print(@PathVariable UUID id, Authentication auth) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).cacheControl(CacheControl.noStore()).header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"courrier.pdf\"").body(pdf.of(people.me(auth), id));
    }

    @GetMapping("/{id}/files/{fileId}")
    @PreAuthorize(READ)
    public ResponseEntity<Resource> file(@PathVariable UUID id, @PathVariable UUID fileId, Authentication auth) {
        DownloadFile f = query.file(people.me(auth), id, fileId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(f.contentType())).cacheControl(CacheControl.noStore()).header(HttpHeaders.CONTENT_DISPOSITION, "inline").body(f.resource());
    }

    @PostMapping("/prepare")
    @PreAuthorize(WRITE)
    public LetterDraft.Draft prepare(@RequestBody LetterDraft.Ask body, Authentication auth) {
        return drafts.prepare(people.me(auth), body);
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(WRITE)
    public ResponseEntity<LetterQuery.Row> create(@RequestPart("letter") LetterService.LetterRequest letter, @RequestPart(value = "files", required = false) List<MultipartFile> files, Authentication auth) {
        AppUser me = people.me(auth);
        return ResponseEntity.status(HttpStatus.CREATED).body(query.one(me, service.create(auth, me, letter, files)));
    }

    @PutMapping("/{id}")
    @PreAuthorize(WRITE)
    public LetterQuery.Row change(@PathVariable UUID id, @RequestBody LetterService.LetterRequest body, Authentication auth) {
        AppUser me = people.me(auth);
        service.change(me, id, body);
        return query.one(me, id);
    }

    @PostMapping("/{id}/issue")
    @PreAuthorize(WRITE)
    public LetterQuery.Row issue(@PathVariable UUID id, @RequestParam Integer version, Authentication auth) {
        AppUser me = people.me(auth);
        service.issue(me, id, version);
        return query.one(me, id);
    }

    @PostMapping(value = "/{id}/stamp", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(WRITE)
    public LetterQuery.Row stamp(@PathVariable UUID id, @RequestPart("stamp") LetterService.StampRequest body, @RequestPart(value = "file", required = false) MultipartFile file, Authentication auth) {
        AppUser me = people.me(auth);
        service.stamp(auth, me, id, body, file);
        return query.one(me, id);
    }

    @PostMapping(value = "/{id}/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(WRITE)
    public LetterQuery.Row addFile(@PathVariable UUID id, @RequestPart("file") MultipartFile file, Authentication auth) {
        AppUser me = people.me(auth);
        service.addFile(auth, me, id, file);
        return query.one(me, id);
    }

    @DeleteMapping("/{id}/files/{fileId}")
    @PreAuthorize(WRITE)
    public LetterQuery.Row removeFile(@PathVariable UUID id, @PathVariable UUID fileId, Authentication auth) {
        AppUser me = people.me(auth);
        service.removeFile(me, id, fileId);
        return query.one(me, id);
    }

    @PostMapping("/{id}/close")
    @PreAuthorize(WRITE)
    public LetterQuery.Row close(@PathVariable UUID id, @RequestBody LetterService.WhyRequest body, Authentication auth) {
        AppUser me = people.me(auth);
        service.close(me, id, body);
        return query.one(me, id);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize(WRITE)
    public LetterQuery.Row cancel(@PathVariable UUID id, @RequestBody LetterService.WhyRequest body, Authentication auth) {
        AppUser me = people.me(auth);
        service.cancel(me, id, body);
        return query.one(me, id);
    }

    @PutMapping("/settings")
    @PreAuthorize(RULES)
    public ResponseEntity<Void> rules(@RequestBody LetterSettings.Settings body, Authentication auth) {
        settings.change(people.me(auth), body);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/models")
    @PreAuthorize(RULES)
    public Map<String, UUID> addModel(@RequestBody LetterModels.ModelRequest body, Authentication auth) {
        return Map.of("id", models.save(people.me(auth), null, body));
    }

    @PutMapping("/models/{id}")
    @PreAuthorize(RULES)
    public ResponseEntity<Void> changeModel(@PathVariable UUID id, @RequestBody LetterModels.ModelRequest body, Authentication auth) {
        models.save(people.me(auth), id, body);
        return ResponseEntity.noContent().build();
    }
}
