package tn.hydra.quality.site;

import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.common.PageResponse;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.user.AppUser;

import java.util.List;
import java.util.UUID;

/**
 * T123 « Essais du chantier » (docs/modules/market/essais-chantier.md). HTTP only.
 *   GET  /api/site-tests(/export)?project&state&test&result&q&page&size, /options, /start?projectId, /{id}, /{id}/files/{documentId}
 *   POST /api/site-tests, PUT /{id}, POST /{id}/files, /{id}/cancel          the author, or who checks
 *   POST /{id}/accept, /{id}/give-back                                       who checks: the rights of the test reports
 *   PUT  /settings, /kinds/{testId}                                          who changes the rules of the company
 */
@RestController
@RequestMapping("/api/site-tests")
public class SiteTestController {

    private static final String NOTE = "hasAuthority('PERM_TEST_NOTE')";
    private static final String CHECK = "hasAuthority('PERM_TEST_NOTE') and hasAnyAuthority('PERM_MARKET_WRITE', 'PERM_FIELD_CHECK', 'PERM_QUALITY_WRITE')";
    private static final String RULES = "hasAuthority('PERM_TEST_NOTE') and hasAuthority('PERM_ORG_SETTINGS')";

    public record Options(List<SiteTestQuery.Choice> projects, List<SiteTestSettings.Kind> kinds, SiteTestSettings.Settings settings) {}

    public record WhyBody(String reason, Integer version) {}

    private final SiteTestQuery query;
    private final SiteTestService service;
    private final SiteTestSettings settings;

    public SiteTestController(SiteTestQuery query, SiteTestService service, SiteTestSettings settings) {
        this.query = query;
        this.service = service;
        this.settings = settings;
    }

    @GetMapping
    @PreAuthorize(NOTE)
    public PageResponse<SiteTestQuery.Row> list(@RequestParam(defaultValue = "") List<String> project, @RequestParam(defaultValue = "") List<String> state, @RequestParam(defaultValue = "") List<String> test,
                                                @RequestParam(defaultValue = "") List<String> result, @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page,
                                                @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return query.page(query.me(auth), new SiteTestQuery.Filter(project, state, test, result, q), page, size);
    }

    @GetMapping("/export")
    @PreAuthorize(NOTE)
    public ResponseEntity<byte[]> export(@RequestParam(defaultValue = "") List<String> project, @RequestParam(defaultValue = "") List<String> state, @RequestParam(defaultValue = "") List<String> test,
                                         @RequestParam(defaultValue = "") List<String> result, @RequestParam(required = false) String q, Authentication auth) {
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"essais-du-chantier.xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(query.export(query.me(auth), new SiteTestQuery.Filter(project, state, test, result, q)));
    }

    @GetMapping("/options")
    @PreAuthorize(NOTE)
    public Options options(Authentication auth) {
        AppUser me = query.me(auth);
        return new Options(query.projects(me), settings.kinds(me.getOrgId()), settings.of(me.getOrgId()));
    }

    @GetMapping("/start")
    @PreAuthorize(NOTE)
    public SiteTestQuery.Start start(@RequestParam UUID projectId, Authentication auth) { return query.start(query.me(auth), projectId); }

    @GetMapping("/{id}")
    @PreAuthorize(NOTE)
    public SiteTestQuery.Row one(@PathVariable UUID id, Authentication auth) { return query.one(query.me(auth), id); }

    @GetMapping("/{id}/files/{documentId}")
    @PreAuthorize(NOTE)
    public ResponseEntity<Resource> file(@PathVariable UUID id, @PathVariable UUID documentId, Authentication auth) {
        DownloadFile f = query.file(query.me(auth), id, documentId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(f.contentType())).cacheControl(CacheControl.noStore()).header(HttpHeaders.CONTENT_DISPOSITION, "inline").body(f.resource());
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(NOTE)
    public SiteTestQuery.Row create(@RequestPart("test") SiteTestService.NewTest test, @RequestPart(value = "files", required = false) List<MultipartFile> files, Authentication auth) {
        return one(service.create(auth, query.me(auth), test, files), auth);
    }

    @PutMapping("/{id}")
    @PreAuthorize(NOTE)
    public SiteTestQuery.Row change(@PathVariable UUID id, @RequestBody SiteTestService.NewTest body, Authentication auth) {
        service.change(query.me(auth), id, body);
        return one(id, auth);
    }

    @PostMapping(value = "/{id}/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(NOTE)
    public SiteTestQuery.Row addFile(@PathVariable UUID id, @RequestPart("file") MultipartFile file, Authentication auth) {
        service.addFile(auth, query.me(auth), id, file);
        return one(id, auth);
    }

    @PostMapping("/{id}/accept")
    @PreAuthorize(CHECK)
    public SiteTestQuery.Row accept(@PathVariable UUID id, @RequestBody WhyBody body, Authentication auth) {
        service.accept(query.me(auth), id, body.version());
        return one(id, auth);
    }

    @PostMapping("/{id}/give-back")
    @PreAuthorize(CHECK)
    public SiteTestQuery.Row giveBack(@PathVariable UUID id, @RequestBody WhyBody body, Authentication auth) {
        service.giveBack(query.me(auth), id, body.reason(), body.version());
        return one(id, auth);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize(NOTE)
    public SiteTestQuery.Row cancel(@PathVariable UUID id, @RequestBody WhyBody body, Authentication auth) {
        service.cancel(query.me(auth), id, body.reason(), body.version());
        return one(id, auth);
    }

    @PutMapping("/settings")
    @PreAuthorize(RULES)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void rules(@RequestBody SiteTestSettings.Settings body, Authentication auth) { settings.change(query.me(auth), body); }

    @PutMapping("/kinds/{testId}")
    @PreAuthorize(RULES)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void kind(@PathVariable UUID testId, @RequestBody SiteTestSettings.KindRequest body, Authentication auth) { settings.change(query.me(auth), testId, body); }
}
