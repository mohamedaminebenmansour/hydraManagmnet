package tn.hydra.market;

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

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T27 (docs/modules/market/spec.md): the client market of a chantier and its décomptes. HTTP only; the rules are in the services.
 *   GET    /api/markets                         the list, each with its account
 *   GET    /api/markets/export?project=&party=&state=&q=  Excel of the list
 *   GET    /api/markets/options                 chantiers and clients for the form
 *   POST   /api/markets                         new market
 *   GET    /api/markets/{id}                    the market page
 *   PUT    /api/markets/{id}                    change the market (rates locked once a décompte is issued)
 *   POST   /api/markets/{id}/opening/preview    the account a starting position gives, before saving (T55)
 *   PUT    /api/markets/{id}/opening            record or correct it
 *   DELETE /api/markets/{id}/opening?version=   take it back
 *   POST   /api/markets/{id}/decomptes/preview?end=  figures of a décompte before saving, at the rates of its last day
 *   POST   /api/markets/{id}/decomptes          new décompte (draft)
 *   PUT    /api/markets/decomptes/{did}         change a draft
 *   POST   /api/markets/decomptes/{did}/issue   issue it (frozen)
 *   DELETE /api/markets/decomptes/{did}?version= abandon a draft
 *   GET    /api/markets/decomptes/{did}/excel   « Exporter le décompte »
 *   T88 (vie-du-decompte.md): see MarketLifeController
 */
@RestController
@RequestMapping("/api/markets")
public class MarketController {

    private static final String READ = "hasAuthority('PERM_MARKET_READ')";
    private static final String WRITE = "hasAuthority('PERM_MARKET_WRITE')";
    private static final String ISSUE = "hasAuthority('PERM_MARKET_ISSUE')";
    private static final MediaType XLSX = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final MarketAccess access;
    private final MarketQuery query;
    private final MarketDetail detail;
    private final MarketService markets;
    private final DecompteService decomptes;
    private final MarketOpeningService openings;

    public MarketController(MarketAccess access, MarketQuery query, MarketDetail detail, MarketService markets, DecompteService decomptes,
                            MarketOpeningService openings) {
        this.openings = openings;
        this.access = access;
        this.query = query;
        this.detail = detail;
        this.markets = markets;
        this.decomptes = decomptes;
    }

    public record Created(UUID id) {}

    public record Warnings(List<String> warnings) {}

    /** reason: when a control of the company asks for one. */
    public record IssueBody(Integer version, String reason) {}

    @GetMapping
    @PreAuthorize(READ)
    public Map<String, Object> list(Authentication auth) {
        var me = access.me(auth);
        return Map.of("rows", query.list(me), "canWrite", access.has(me, MarketAccess.WRITE));
    }

    @GetMapping("/export")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> export(@RequestParam(defaultValue = "") List<String> project, @RequestParam(defaultValue = "") List<String> party,
                                         @RequestParam(defaultValue = "") List<String> state, @RequestParam(required = false) String q, Authentication auth) {
        return file(query.export(access.me(auth), project, party, state, q), "marches-clients-" + LocalDate.now(MarketAccess.TUNIS) + ".xlsx");
    }

    @GetMapping("/options")
    @PreAuthorize(WRITE)
    public MarketService.Options options(Authentication auth) {
        return markets.options(access.me(auth));
    }

    @PostMapping
    @PreAuthorize(WRITE)
    public Created create(@RequestBody MarketService.MarketRequest body, Authentication auth) {
        return new Created(markets.create(access.me(auth), body));
    }

    @GetMapping("/{id}")
    @PreAuthorize(READ)
    public MarketDetail.Detail read(@PathVariable UUID id, Authentication auth) {
        return detail.read(access.me(auth), id);
    }

    @PutMapping("/{id}")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> change(@PathVariable UUID id, @RequestBody MarketService.MarketRequest body, Authentication auth) {
        markets.change(access.me(auth), id, body);
        return ResponseEntity.noContent().build();
    }

    /** T55: the starting position of a market already running before HYDRA. */
    @PostMapping("/{id}/opening/preview")
    @PreAuthorize(ISSUE)
    public MarketOpeningService.Preview previewOpening(@PathVariable UUID id, @RequestBody MarketOpeningService.OpeningRequest body, Authentication auth) {
        return openings.preview(access.me(auth), id, body);
    }

    @PutMapping("/{id}/opening")
    @PreAuthorize(ISSUE)
    public ResponseEntity<Void> saveOpening(@PathVariable UUID id, @RequestBody MarketOpeningService.OpeningRequest body, Authentication auth) {
        openings.save(access.me(auth), id, body);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}/opening")
    @PreAuthorize(ISSUE)
    public ResponseEntity<Void> removeOpening(@PathVariable UUID id, @RequestParam Integer version, Authentication auth) {
        openings.remove(access.me(auth), id, version);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{id}/decomptes/preview")
    @PreAuthorize(WRITE)
    public DecompteService.Preview preview(@PathVariable UUID id, @RequestBody List<DecompteService.Qty> body, @RequestParam(required = false) LocalDate end,
                                           Authentication auth) {
        return decomptes.preview(access.me(auth), id, body, end);
    }

    @PostMapping("/{id}/decomptes")
    @PreAuthorize(WRITE)
    public Created open(@PathVariable UUID id, @RequestBody DecompteService.DecompteRequest body, Authentication auth) {
        return new Created(decomptes.open(access.me(auth), id, body));
    }

    @PutMapping("/decomptes/{did}")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> change(@PathVariable UUID did, @RequestBody DecompteService.DecompteRequest body, Authentication auth) {
        decomptes.change(access.me(auth), did, body);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/decomptes/{did}/issue")
    @PreAuthorize(ISSUE)
    public Warnings issue(@PathVariable UUID did, @RequestBody IssueBody body, Authentication auth) {
        return new Warnings(decomptes.issue(access.me(auth), did, body == null ? null : body.version(), body == null ? null : body.reason()));
    }

    /** D249: only while the client has nothing in hand. Answers the draft that takes its place. */
    @PostMapping("/decomptes/{did}/take-back")
    @PreAuthorize(ISSUE)
    public Map<String, UUID> takeBack(@PathVariable UUID did, @RequestBody IssueBody body, Authentication auth) {
        return Map.of("id", decomptes.takeBack(access.me(auth), did, body == null ? null : body.version(), body == null ? null : body.reason()));
    }

    @DeleteMapping("/decomptes/{did}")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> abandon(@PathVariable UUID did, @RequestParam Integer version, Authentication auth) {
        decomptes.abandon(access.me(auth), did, version);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/decomptes/{did}/excel")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> excel(@PathVariable UUID did, Authentication auth) {
        var me = access.me(auth);
        return file(detail.excel(me, did), detail.fileName(me, did));
    }

    private static ResponseEntity<byte[]> file(byte[] body, String name) {
        return ResponseEntity.ok().contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(name).build().toString()).body(body);
    }
}
