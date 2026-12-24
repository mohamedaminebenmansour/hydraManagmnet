package tn.hydra.purchase.quote;

import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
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
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.purchase.match.MatchAccess;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** T135 « Devis » (docs/modules/purchase/devis.md). HTTP only; every writing answers with the quote as it is now. */
@RestController
@RequestMapping("/api/quotes")
public class QuoteController {

    private static final String READ = "hasAuthority('PERM_PURCHASE_READ')";
    private static final String WRITE = "hasAuthority('PERM_PURCHASE_WRITE')";
    static final MediaType XLSX = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    public record Ask(UUID supplierId, List<SupplierNames.Words> lines) {}

    public record Why(Integer version, String reason) {}

    public record Link(UUID itemId, BigDecimal factor) {}

    private final MatchAccess access;
    private final QuoteQuery query;
    private final QuoteService service;
    private final SupplierNames names;

    public QuoteController(MatchAccess access, QuoteQuery query, QuoteService service, SupplierNames names) {
        this.access = access;
        this.query = query;
        this.service = service;
        this.names = names;
    }

    @GetMapping
    @PreAuthorize(READ)
    public QuoteQuery.Page list(@RequestParam(required = false) List<UUID> projectId, @RequestParam(required = false) List<UUID> supplierId, @RequestParam(required = false) List<String> status,
                                @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return query.page(access.me(auth), new QuoteQuery.Filter(projectId, supplierId, status, q), page, size);
    }

    @GetMapping("/export")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> export(@RequestParam(required = false) List<UUID> projectId, @RequestParam(required = false) List<UUID> supplierId,
                                         @RequestParam(required = false) List<String> status, @RequestParam(required = false) String q, Authentication auth) {
        return sheet("devis.xlsx", query.export(access.me(auth), new QuoteQuery.Filter(projectId, supplierId, status, q)));
    }

    /** Which material each line is: known from before, or proposed. Changes nothing. */
    @PostMapping("/names")
    @PreAuthorize(WRITE)
    public List<SupplierNames.Match> names(@RequestBody Ask body, Authentication auth) { return names.find(access.me(auth), body.supplierId(), body.lines()); }

    @GetMapping("/{id}")
    @PreAuthorize(READ)
    public QuoteQuery.Quote one(@PathVariable UUID id, Authentication auth) { return query.one(access.me(auth), id); }

    @PostMapping
    @PreAuthorize(WRITE)
    public QuoteQuery.Quote create(@RequestBody QuoteService.Draft body, Authentication auth) {
        AppUser me = access.me(auth);
        return query.one(me, service.create(me, body));
    }

    @PutMapping("/{id}")
    @PreAuthorize(WRITE)
    public QuoteQuery.Quote save(@PathVariable UUID id, @RequestBody QuoteService.Draft body, Authentication auth) {
        service.save(access.me(auth), id, body);
        return one(id, auth);
    }

    @PostMapping("/{id}/check")
    @PreAuthorize(WRITE)
    public QuoteQuery.Quote check(@PathVariable UUID id, @RequestBody Why body, Authentication auth) {
        service.confirm(access.me(auth), id, body.version(), body.reason());
        return one(id, auth);
    }

    @PostMapping("/{id}/correct")
    @PreAuthorize(WRITE)
    public QuoteQuery.Quote correct(@PathVariable UUID id, Authentication auth) {
        AppUser me = access.me(auth);
        return query.one(me, service.correct(me, id));
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize(WRITE)
    public QuoteQuery.Quote cancel(@PathVariable UUID id, @RequestBody Why body, Authentication auth) {
        service.cancel(access.me(auth), id, body.version(), body.reason());
        return one(id, auth);
    }

    @PutMapping("/{id}/lines/{lineId}/item")
    @PreAuthorize(WRITE)
    public QuoteQuery.Quote link(@PathVariable UUID id, @PathVariable UUID lineId, @RequestBody Link body, Authentication auth) {
        service.link(access.me(auth), id, lineId, body.itemId(), body.factor());
        return one(id, auth);
    }

    @PostMapping(value = "/{id}/paper", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(WRITE)
    public QuoteQuery.Quote addPaper(@PathVariable UUID id, @RequestPart("file") MultipartFile file, Authentication auth) {
        service.paper(auth, access.me(auth), id, file);
        return one(id, auth);
    }

    @GetMapping("/{id}/paper")
    @PreAuthorize(READ)
    public ResponseEntity<Resource> paper(@PathVariable UUID id, Authentication auth) {
        DownloadFile f = query.paper(access.me(auth), id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(f.contentType())).cacheControl(CacheControl.noStore()).header(HttpHeaders.CONTENT_DISPOSITION, "inline").body(f.resource());
    }

    static ResponseEntity<byte[]> sheet(String name, byte[] file) {
        return ResponseEntity.ok().contentType(XLSX).header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString()).body(file);
    }
}
