package tn.hydra.machine;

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
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.field.SiteEntryQuery;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * T171 (docs/modules/field/engins.md).
 *   GET  /api/machines, /{id}?year, /breakdowns/{id}/photo      MACHINE_READ; the amounts of /{id} need COST_READ
 *   POST /api/machines/breakdowns                               MACHINE_READ on the chantier
 *   POST /api/machines/breakdowns/{id}/missing, /repaired       MACHINE_REPAIR on the chantier
 *   GET  /api/machines/fuel, /fuel/export                       MACHINE_READ, on the chantiers the person sees (T41, docs/modules/stock/donne-et-pose.md)
 *   POST /api/machines/fuel/words                               STOCK_CONFIRM on the chantier
 *   PUT  /api/machines/{id}/burns                               MACHINE_REPAIR
 *   GET, PUT /api/machines/papers/{FACTURE|MOVEMENT}/{id}       invoice: INVOICE_READ / INVOICE_WRITE; payment: CASH_READ / COST_ASSIGN (checked on the chantier)
 */
@RestController
@RequestMapping("/api/machines")
public class MachineController {

    private static final String READ = "hasAuthority('PERM_MACHINE_READ')", REPAIR = "hasAuthority('PERM_MACHINE_REPAIR')";

    private final SiteEntryQuery people;
    private final MachineQuery query;
    private final Breakdowns breakdowns;
    private final MachinePapers papers;
    private final FuelQuery fuel;
    private final FuelService words;

    public MachineController(SiteEntryQuery people, MachineQuery query, Breakdowns breakdowns, MachinePapers papers, FuelQuery fuel, FuelService words) {
        this.people = people;
        this.query = query;
        this.breakdowns = breakdowns;
        this.papers = papers;
        this.fuel = fuel;
        this.words = words;
    }

    @GetMapping
    @PreAuthorize(READ)
    public MachineQuery.Page page(Authentication auth) { return query.page(people.me(auth)); }

    @GetMapping("/fuel")
    @PreAuthorize(READ)
    public FuelQuery.Page fuel(@RequestParam(required = false) LocalDate month, @RequestParam(required = false) UUID projectId, @RequestParam(required = false) String status,
                               @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return fuel.page(people.me(auth), new FuelQuery.Filter(month, projectId, status, q), page, size);
    }

    @GetMapping("/fuel/export")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> fuelExport(@RequestParam(required = false) LocalDate month, @RequestParam(required = false) UUID projectId, @RequestParam(required = false) String status,
                                             @RequestParam(required = false) String q, Authentication auth) {
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"gasoil.xlsx\"").contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(fuel.export(people.me(auth), new FuelQuery.Filter(month, projectId, status, q)));
    }

    @PostMapping("/fuel/words")
    @PreAuthorize("hasAuthority('PERM_STOCK_CONFIRM')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void explainFuel(@RequestBody FuelService.Word body, Authentication auth) { words.explain(people.me(auth), body); }

    @PutMapping("/{id}/burns")
    @PreAuthorize(REPAIR)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void burns(@PathVariable UUID id, @RequestBody FuelService.Burns body, Authentication auth) { words.burns(people.me(auth), id, body); }

    @GetMapping("/{id}")
    @PreAuthorize(READ)
    public MachineQuery.One one(@PathVariable UUID id, @RequestParam(required = false) Integer year, Authentication auth) {
        return query.one(people.me(auth), id, year, auth.getAuthorities().stream().anyMatch(a -> "PERM_COST_READ".equals(a.getAuthority())));
    }

    @PostMapping(value = "/breakdowns", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(READ)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void report(@RequestPart("breakdown") Breakdowns.NewBreakdown body, @RequestPart(value = "photo", required = false) MultipartFile photo, Authentication auth) {
        breakdowns.report(auth, people.me(auth), body, photo);
    }

    @GetMapping("/breakdowns/{id}/photo")
    @PreAuthorize(READ)
    public ResponseEntity<Resource> photo(@PathVariable UUID id, Authentication auth) {
        DownloadFile f = breakdowns.photo(people.me(auth), id);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(f.contentType())).cacheControl(CacheControl.noStore()).header("Content-Disposition", "inline").body(f.resource());
    }

    @PostMapping("/breakdowns/{id}/missing")
    @PreAuthorize(REPAIR)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void missing(@PathVariable UUID id, @RequestBody Breakdowns.Missing body, Authentication auth) { breakdowns.missing(people.me(auth), id, body); }

    @PostMapping("/breakdowns/{id}/repaired")
    @PreAuthorize(REPAIR)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void repaired(@PathVariable UUID id, @RequestBody Breakdowns.Repair body, Authentication auth) { breakdowns.repaired(people.me(auth), id, body); }

    @GetMapping("/papers/{kind}/{id}")
    @PreAuthorize("hasAnyAuthority('PERM_INVOICE_READ', 'PERM_CASH_READ')")
    public MachinePapers.Card paper(@PathVariable MachinePapers.Kind kind, @PathVariable UUID id, Authentication auth) { return papers.card(people.me(auth), kind, id); }

    @PutMapping("/papers/{kind}/{id}")
    @PreAuthorize("hasAnyAuthority('PERM_INVOICE_WRITE', 'PERM_COST_ASSIGN')")
    public MachinePapers.Card name(@PathVariable MachinePapers.Kind kind, @PathVariable UUID id, @RequestBody List<MachinePapers.Line> lines, Authentication auth) {
        return papers.name(people.me(auth), kind, id, lines);
    }
}
