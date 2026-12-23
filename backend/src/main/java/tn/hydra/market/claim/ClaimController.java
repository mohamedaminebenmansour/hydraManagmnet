package tn.hydra.market.claim;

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
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.market.MarketAccess;
import tn.hydra.user.AppUser;

import java.util.List;
import java.util.UUID;

/** R-54-12 « Argent à réclamer ». HTTP only. Read: who reads the markets. Ask: who follows the market, or the person who follows the payments (as CB10). */
@RestController
@RequestMapping("/api/claims")
public class ClaimController {

    private static final String READ = "hasAuthority('PERM_MARKET_READ')";
    private static final String WRITE = "hasAuthority('PERM_MARKET_READ') and hasAnyAuthority('PERM_MARKET_WRITE', 'PERM_CASH_DRAFT')";
    private static final String RULES = "hasAuthority('PERM_ORG_SETTINGS')";

    public record Options(List<String> projects, ClaimSettings.Settings settings, List<ClaimSettings.RateRow> rates) {}

    private final MarketAccess access;
    private final ClaimQuery query;
    private final ClaimService service;
    private final ClaimSettings settings;

    public ClaimController(MarketAccess access, ClaimQuery query, ClaimService service, ClaimSettings settings) {
        this.access = access;
        this.query = query;
        this.service = service;
        this.settings = settings;
    }

    @GetMapping
    @PreAuthorize(READ)
    public ClaimQuery.Page page(@RequestParam(required = false) List<String> project, @RequestParam(required = false) List<String> state, @RequestParam(required = false) List<String> kind,
                                @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return query.page(access.me(auth), new ClaimQuery.Filter(project, state, kind, q), page, size);
    }

    @GetMapping("/export")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> export(@RequestParam(required = false) List<String> project, @RequestParam(required = false) List<String> state, @RequestParam(required = false) List<String> kind,
                                         @RequestParam(required = false) String q, Authentication auth) {
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("argent-a-reclamer.xlsx").build().toString())
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(query.export(access.me(auth), new ClaimQuery.Filter(project, state, kind, q)));
    }

    @GetMapping("/options")
    @PreAuthorize(READ)
    public Options options(Authentication auth) {
        AppUser me = access.me(auth);
        return new Options(query.projects(me), settings.of(me.getOrgId()), settings.rates(me.getOrgId()));
    }

    @GetMapping("/{id}")
    @PreAuthorize(READ)
    public ClaimQuery.Row one(@PathVariable UUID id, Authentication auth) {
        return query.one(access.me(auth), id);
    }

    @PostMapping
    @PreAuthorize(WRITE)
    public ClaimQuery.Row create(@RequestBody ClaimService.ClaimRequest body, Authentication auth) {
        AppUser me = access.me(auth);
        return query.one(me, service.create(me, body));
    }

    @PutMapping("/{id}")
    @PreAuthorize(WRITE)
    public ClaimQuery.Row change(@PathVariable UUID id, @RequestBody ClaimService.ClaimRequest body, Authentication auth) {
        AppUser me = access.me(auth);
        service.change(me, id, body);
        return query.one(me, id);
    }

    @PostMapping("/{id}/asked")
    @PreAuthorize(WRITE)
    public ClaimQuery.Row asked(@PathVariable UUID id, @RequestBody ClaimService.AskedRequest body, Authentication auth) {
        AppUser me = access.me(auth);
        service.asked(me, id, body);
        return query.one(me, id);
    }

    @PostMapping("/{id}/answer")
    @PreAuthorize(WRITE)
    public ClaimQuery.Row answer(@PathVariable UUID id, @RequestBody ClaimService.AnswerRequest body, Authentication auth) {
        AppUser me = access.me(auth);
        service.answer(me, id, body);
        return query.one(me, id);
    }

    @PostMapping("/{id}/undo")
    @PreAuthorize(WRITE)
    public ClaimQuery.Row undo(@PathVariable UUID id, @RequestParam Integer version, Authentication auth) {
        AppUser me = access.me(auth);
        service.undo(me, id, version);
        return query.one(me, id);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> cancel(@PathVariable UUID id, @RequestBody ClaimService.WhyRequest body, Authentication auth) {
        service.cancel(access.me(auth), id, body);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/settings")
    @PreAuthorize(RULES)
    public ResponseEntity<Void> settings(@RequestBody ClaimSettings.Settings body, Authentication auth) {
        settings.change(access.me(auth), body);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/rates")
    @PreAuthorize(RULES)
    public ResponseEntity<Void> addRate(@RequestBody ClaimSettings.RateRequest body, Authentication auth) {
        settings.addRate(access.me(auth), body);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/rates/{id}")
    @PreAuthorize(RULES)
    public ResponseEntity<Void> cancelRate(@PathVariable UUID id, Authentication auth) {
        settings.cancelRate(access.me(auth), id);
        return ResponseEntity.noContent().build();
    }
}
