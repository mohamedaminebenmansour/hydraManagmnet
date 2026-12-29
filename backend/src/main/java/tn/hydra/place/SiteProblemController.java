package tn.hydra.place;

import org.springframework.http.HttpStatus;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.common.ExcelTable;
import tn.hydra.ticket.TicketAccess;
import tn.hydra.ticket.TicketProblems;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/** « Problèmes » (docs/modules/place/problemes.md). The visibility is the one of the tickets. */
@RestController
@RequestMapping("/api/places/problems")
@PreAuthorize("hasAuthority('PERM_TICKET_READ')")
public class SiteProblemController {

    private final PlaceAccess access;
    private final SiteProblems problems;
    private final TicketProblems read;

    public SiteProblemController(PlaceAccess access, SiteProblems problems, TicketProblems read) {
        this.access = access;
        this.problems = problems;
        this.read = read;
    }

    @GetMapping
    public TicketProblems.Page page(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) String state, @RequestParam(required = false) String kind, @RequestParam(required = false) UUID lineId, @RequestParam(required = false) UUID pieceId,
                                    @RequestParam(defaultValue = "12") int months, @RequestParam(defaultValue = "0") int page, Authentication auth) {
        return read.page(access.me(auth), new TicketProblems.Filter(projectId, state, kind, lineId, pieceId, months), page);
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) String state, @RequestParam(required = false) String kind, @RequestParam(required = false) UUID lineId, @RequestParam(required = false) UUID pieceId,
                                         @RequestParam(defaultValue = "12") int months, Authentication auth) {
        return ExcelTable.file("problemes.xlsx", read.excel(access.me(auth), new TicketProblems.Filter(projectId, state, kind, lineId, pieceId, months)));
    }

    /** « Déjà vu »: what solved this kind of problem before. */
    @GetMapping("/before")
    public List<TicketProblems.Problem> before(@RequestParam UUID projectId, @RequestParam String kind, Authentication auth) { return read.before(access.me(auth), projectId, kind); }

    @PostMapping
    @PreAuthorize("hasAuthority('PERM_TICKET_WRITE')")
    public Map<String, UUID> say(@RequestBody SiteProblems.Say body, Authentication auth) { return Map.of("id", problems.say(auth, access.me(auth), body)); }

    /** T363, « Confier à… »: for who said it, and for who checks the chantier. */
    @GetMapping("/{id}/people")
    @PreAuthorize("hasAuthority('PERM_TICKET_WRITE')")
    public List<TicketAccess.Taker> people(@PathVariable UUID id, Authentication auth) { return read.takers(auth, access.me(auth), id); }

    @PutMapping("/{id}/person")
    @PreAuthorize("hasAuthority('PERM_TICKET_WRITE')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void give(@PathVariable UUID id, @RequestBody TicketProblems.Give body, Authentication auth) { read.give(auth, access.me(auth), id, body.personId()); }

    @PostMapping("/{id}/solve")
    @PreAuthorize("hasAuthority('PERM_TICKET_WRITE')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void solve(@PathVariable UUID id, @RequestBody SiteProblems.Solve body, Authentication auth) { problems.solve(auth, access.me(auth), id, body); }
}
