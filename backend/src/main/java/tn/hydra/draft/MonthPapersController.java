package tn.hydra.draft;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.market.MarketAccess;

import java.time.LocalDate;
import java.util.UUID;

/** T380: the papers of the month of a chantier. It prepares drafts; validating and issuing stay where they were. */
@RestController
@RequestMapping("/api/month-papers")
@PreAuthorize("hasAnyAuthority('PERM_MARKET_WRITE', 'PERM_SUBCONTRACT_WRITE')")
public class MonthPapersController {

    private final MarketAccess people;
    private final MonthPapers papers;

    public MonthPapersController(MarketAccess people, MonthPapers papers) {
        this.people = people;
        this.papers = papers;
    }

    /** projectId: absent = the first chantier of this person. end: the last day of the papers; absent = the month that just ended, then today. */
    @GetMapping
    public MonthPapers.Page page(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate end, Authentication auth) { return papers.page(people.me(auth), projectId, end); }

    @PostMapping
    public MonthPapers.Page prepare(@RequestBody MonthPapers.Asked body, Authentication auth) { return papers.prepare(people.me(auth), body); }
}
