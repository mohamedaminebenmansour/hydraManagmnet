package tn.hydra.field.meeting;

import org.springframework.format.annotation.DateTimeFormat;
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
import tn.hydra.field.SiteEntryQuery;

import java.time.LocalDate;
import java.util.UUID;

/** « Réunion de chantier » (docs/modules/field/reunion.md): who reads the sheets of a chantier reads its meetings; who checks them writes. */
@RestController
@RequestMapping("/api/site-meetings")
@PreAuthorize("hasAuthority('PERM_SITE_DAY_READ')")
public class MeetingController {

    private final SiteEntryQuery people;
    private final MeetingBoard board;
    private final Meetings meetings;

    public MeetingController(SiteEntryQuery people, MeetingBoard board, Meetings meetings) {
        this.people = people;
        this.board = board;
        this.meetings = meetings;
    }

    @GetMapping
    public MeetingBoard.Page page(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate day, Authentication auth) {
        return board.page(people.me(auth), projectId, day);
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam UUID projectId, Authentication auth) {
        return ExcelTable.file("decisions.xlsx", board.export(people.me(auth), projectId));
    }

    @PutMapping
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void save(@RequestBody Meetings.Write body, Authentication auth) {
        meetings.save(people.me(auth), body);
    }

    @PostMapping("/decisions")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void decide(@RequestBody Meetings.NewDecision body, Authentication auth) {
        meetings.decide(auth, people.me(auth), body);
    }

    @PostMapping("/decisions/{id}/done")
    @PreAuthorize("hasAuthority('PERM_FIELD_CHECK')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void done(@PathVariable UUID id, @RequestBody Meetings.Done body, Authentication auth) {
        meetings.done(people.me(auth), id, body);
    }
}
