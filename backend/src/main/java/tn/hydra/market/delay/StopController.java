package tn.hydra.market.delay;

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

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T94 « Arrêts ». HTTP only.
 *   GET  /api/stops(/export)?project&state&cause&q&page&size, /options, /{id}, /{id}/files/{fileId}   who declares, or reads the market
 *   POST /api/stops, PUT /{id}, POST|DELETE /{id}/files, POST /{id}/cancel                            the site, or who follows the market
 *   POST /{id}/request, /{id}/refuse, /{id}/undo                                                     who follows the market (checked again in the service)
 *   PUT  /api/stops/settings, POST /causes, PUT /causes/{id}                                          who changes the rules of the company
 */
@RestController
@RequestMapping("/api/stops")
public class StopController {

    private static final String READ = "hasAnyAuthority('PERM_STOP_DECLARE', 'PERM_MARKET_READ')";
    private static final String SITE = "hasAnyAuthority('PERM_STOP_DECLARE', 'PERM_MARKET_WRITE')";
    private static final String FOLLOW = "hasAuthority('PERM_MARKET_WRITE')";
    private static final String RULES = "hasAuthority('PERM_ORG_SETTINGS')";

    private final MarketAccess access;
    private final StopQuery query;
    private final StopService service;
    private final DelaySettings settings;

    public StopController(MarketAccess access, StopQuery query, StopService service, DelaySettings settings) {
        this.access = access;
        this.query = query;
        this.service = service;
        this.settings = settings;
    }

    /** projects: where this person may declare a stop. */
    public record Options(List<StopQuery.Choice> projects, List<DelaySettings.Cause> causes, DelaySettings.Settings settings) {}

    @GetMapping
    @PreAuthorize(READ)
    public PageResponse<StopQuery.Row> list(@RequestParam(defaultValue = "") List<String> project, @RequestParam(defaultValue = "") List<String> state, @RequestParam(defaultValue = "") List<String> cause,
                                            @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return query.page(access.me(auth), new StopQuery.Filter(project, state, cause, q), page, size);
    }

    @GetMapping("/export")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> export(@RequestParam(defaultValue = "") List<String> project, @RequestParam(defaultValue = "") List<String> state, @RequestParam(defaultValue = "") List<String> cause,
                                         @RequestParam(required = false) String q, Authentication auth) {
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"arrets-" + Words.today() + ".xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(query.export(access.me(auth), new StopQuery.Filter(project, state, cause, q)));
    }

    @GetMapping("/options")
    @PreAuthorize("hasAnyAuthority('PERM_STOP_DECLARE', 'PERM_MARKET_READ', 'PERM_ORG_SETTINGS')")
    public Options options(Authentication auth) {
        var me = access.me(auth);
        return new Options(query.projects(me), settings.causes(me.getOrgId()), settings.of(me.getOrgId()));
    }

    @GetMapping("/{id}")
    @PreAuthorize(READ)
    public StopQuery.Row one(@PathVariable UUID id, Authentication auth) {
        return query.one(access.me(auth), id);
    }

    @GetMapping("/{id}/files/{fileId}")
    @PreAuthorize(READ)
    public ResponseEntity<Resource> file(@PathVariable UUID id, @PathVariable UUID fileId, Authentication auth) {
        return send(query.file(access.me(auth), id, fileId));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('PERM_STOP_DECLARE')")
    public ResponseEntity<StopQuery.Row> declare(@RequestPart("stop") StopService.StopRequest stop, @RequestPart(value = "files", required = false) List<MultipartFile> files, Authentication auth) {
        var me = access.me(auth);
        return ResponseEntity.status(HttpStatus.CREATED).body(query.one(me, service.declare(auth, me, stop, files)));
    }

    @PutMapping("/{id}")
    @PreAuthorize(SITE)
    public StopQuery.Row change(@PathVariable UUID id, @RequestBody StopService.StopRequest body, Authentication auth) {
        var me = access.me(auth);
        service.change(me, id, body);
        return query.one(me, id);
    }

    @PostMapping(value = "/{id}/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(SITE)
    public StopQuery.Row addFile(@PathVariable UUID id, @RequestParam String kind, @RequestPart("file") MultipartFile file, Authentication auth) {
        var me = access.me(auth);
        service.addFile(auth, me, id, kind, file);
        return query.one(me, id);
    }

    @DeleteMapping("/{id}/files/{fileId}")
    @PreAuthorize(SITE)
    public StopQuery.Row removeFile(@PathVariable UUID id, @PathVariable UUID fileId, Authentication auth) {
        var me = access.me(auth);
        service.removeFile(me, id, fileId);
        return query.one(me, id);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize(SITE)
    public ResponseEntity<Void> cancel(@PathVariable UUID id, @RequestBody StopService.CancelRequest body, Authentication auth) {
        service.cancel(access.me(auth), id, body);
        return ResponseEntity.noContent().build();
    }

    @PostMapping(value = "/{id}/request", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(FOLLOW)
    public StopQuery.Row request(@PathVariable UUID id, @RequestPart("answer") StopService.AnswerRequest body, @RequestPart(value = "file", required = false) MultipartFile file, Authentication auth) {
        var me = access.me(auth);
        service.request(auth, me, id, body, file);
        return query.one(me, id);
    }

    @PostMapping(value = "/{id}/refuse", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(FOLLOW)
    public StopQuery.Row refuse(@PathVariable UUID id, @RequestPart("answer") StopService.AnswerRequest body, @RequestPart(value = "file", required = false) MultipartFile file, Authentication auth) {
        var me = access.me(auth);
        service.refuse(auth, me, id, body, file);
        return query.one(me, id);
    }

    @PostMapping("/{id}/undo")
    @PreAuthorize(FOLLOW)
    public StopQuery.Row undo(@PathVariable UUID id, @RequestParam Integer version, Authentication auth) {
        var me = access.me(auth);
        service.undo(me, id, version);
        return query.one(me, id);
    }

    @PutMapping("/settings")
    @PreAuthorize(RULES)
    public ResponseEntity<Void> rules(@RequestBody DelaySettings.Settings body, Authentication auth) {
        settings.change(access.me(auth), body);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/causes")
    @PreAuthorize(RULES)
    public Map<String, UUID> addCause(@RequestBody DelaySettings.CauseRequest body, Authentication auth) {
        return Map.of("id", settings.saveCause(access.me(auth), null, body));
    }

    @PutMapping("/causes/{id}")
    @PreAuthorize(RULES)
    public ResponseEntity<Void> changeCause(@PathVariable UUID id, @RequestBody DelaySettings.CauseRequest body, Authentication auth) {
        settings.saveCause(access.me(auth), id, body);
        return ResponseEntity.noContent().build();
    }

    static ResponseEntity<Resource> send(DownloadFile f) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(f.contentType())).cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline").body(f.resource());
    }
}
