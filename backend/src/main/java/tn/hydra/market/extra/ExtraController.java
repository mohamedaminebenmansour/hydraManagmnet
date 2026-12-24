package tn.hydra.market.extra;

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
import tn.hydra.document.service.DownloadFile;
import tn.hydra.guard.CompanyLists;
import tn.hydra.market.MarketAccess;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * T122 « Travaux en plus » (docs/modules/market/travaux-en-plus.md). HTTP only.
 *   GET  /api/extra-works(/export)?project&state&cause&q&page&size, /options, /{id}, /{id}/files/{documentId}   who writes them down, or reads the market
 *   GET  /start?projectId, POST, PUT /{id}, POST /{id}/files, /{id}/cancel                                       the site, or who follows the market
 *   PUT  /{id}/price, POST /{id}/drop, /{id}/take-back                                                           who follows the market
 *   PUT  /settings                                                                                               who changes the rules of the company
 */
@RestController
@RequestMapping("/api/extra-works")
public class ExtraController {

    private static final String READ = "hasAnyAuthority('PERM_EXTRA_WRITE', 'PERM_MARKET_READ')";
    private static final String SITE = "hasAnyAuthority('PERM_EXTRA_WRITE', 'PERM_MARKET_WRITE')";
    private static final String FOLLOW = "hasAuthority('PERM_MARKET_WRITE')";

    /** projects: where this person may write one down. */
    public record Options(List<ExtraQuery.Choice> projects, List<String> causes, ExtraSettings.Settings settings) {}

    public record PriceBody(BigDecimal price, Integer version) {}

    public record WhyBody(String reason, Integer version) {}

    private final MarketAccess access;
    private final ExtraQuery query;
    private final ExtraService service;
    private final ExtraSettings settings;
    private final CompanyLists lists;

    public ExtraController(MarketAccess access, ExtraQuery query, ExtraService service, ExtraSettings settings, CompanyLists lists) {
        this.access = access;
        this.query = query;
        this.service = service;
        this.settings = settings;
        this.lists = lists;
    }

    @GetMapping
    @PreAuthorize(READ)
    public ExtraQuery.Page list(@RequestParam(defaultValue = "") List<String> project, @RequestParam(defaultValue = "") List<String> state, @RequestParam(defaultValue = "") List<String> cause,
                                @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return query.page(access.me(auth), new ExtraQuery.Filter(project, state, cause, q), page, size);
    }

    @GetMapping("/export")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> export(@RequestParam(defaultValue = "") List<String> project, @RequestParam(defaultValue = "") List<String> state, @RequestParam(defaultValue = "") List<String> cause,
                                         @RequestParam(required = false) String q, Authentication auth) {
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"travaux-en-plus.xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(query.export(access.me(auth), new ExtraQuery.Filter(project, state, cause, q)));
    }

    @GetMapping("/options")
    @PreAuthorize(READ)
    public Options options(Authentication auth) {
        AppUser me = access.me(auth);
        return new Options(query.projects(me), lists.read(me.getOrgId(), CompanyLists.Kind.EXTRA_CAUSE).stream().map(CompanyLists.Item::label).toList(), settings.of(me.getOrgId()));
    }

    @GetMapping("/start")
    @PreAuthorize("hasAuthority('PERM_EXTRA_WRITE')")
    public ExtraQuery.Start start(@RequestParam UUID projectId, Authentication auth) { return query.start(access.me(auth), projectId); }

    @GetMapping("/{id}")
    @PreAuthorize(READ)
    public ExtraQuery.Row one(@PathVariable UUID id, Authentication auth) { return query.one(access.me(auth), id); }

    @GetMapping("/{id}/files/{documentId}")
    @PreAuthorize(READ)
    public ResponseEntity<Resource> file(@PathVariable UUID id, @PathVariable UUID documentId, Authentication auth) {
        DownloadFile f = query.file(access.me(auth), id, documentId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(f.contentType())).cacheControl(CacheControl.noStore()).header(HttpHeaders.CONTENT_DISPOSITION, "inline").body(f.resource());
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('PERM_EXTRA_WRITE')")
    public ExtraQuery.Row create(@RequestPart("extra") ExtraService.NewExtra extra, @RequestPart(value = "files", required = false) List<MultipartFile> files, Authentication auth) {
        AppUser me = access.me(auth);
        return query.one(me, service.create(auth, me, extra, files));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_EXTRA_WRITE')")
    public ExtraQuery.Row change(@PathVariable UUID id, @RequestBody ExtraService.NewExtra body, Authentication auth) {
        service.change(access.me(auth), id, body);
        return one(id, auth);
    }

    @PostMapping(value = "/{id}/files", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(SITE)
    public ExtraQuery.Row addFile(@PathVariable UUID id, @RequestParam(required = false) String orderRef, @RequestPart("file") MultipartFile file, Authentication auth) {
        service.addFile(auth, access.me(auth), id, orderRef, file);
        return one(id, auth);
    }

    @PutMapping("/{id}/price")
    @PreAuthorize(FOLLOW)
    public ExtraQuery.Row price(@PathVariable UUID id, @RequestBody PriceBody body, Authentication auth) {
        service.price(access.me(auth), id, body.price(), body.version());
        return one(id, auth);
    }

    @PostMapping("/{id}/drop")
    @PreAuthorize(FOLLOW)
    public ExtraQuery.Row drop(@PathVariable UUID id, @RequestBody WhyBody body, Authentication auth) {
        service.drop(access.me(auth), id, body.reason() == null ? "" : body.reason(), body.version());
        return one(id, auth);
    }

    @PostMapping("/{id}/take-back")
    @PreAuthorize(FOLLOW)
    public ExtraQuery.Row takeBack(@PathVariable UUID id, @RequestBody WhyBody body, Authentication auth) {
        service.drop(access.me(auth), id, null, body.version());
        return one(id, auth);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize(SITE)
    public ExtraQuery.Row cancel(@PathVariable UUID id, @RequestBody WhyBody body, Authentication auth) {
        service.cancel(access.me(auth), id, body.reason(), body.version());
        return one(id, auth);
    }

    @PutMapping("/settings")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void rules(@RequestBody ExtraSettings.Settings body, Authentication auth) { settings.change(access.me(auth), body); }
}
