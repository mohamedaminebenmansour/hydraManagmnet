package tn.hydra.letter.dated;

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
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.util.UUID;

/** « Papiers à renouveler » (docs/modules/letter/papiers.md). HTTP only: the rights of « Courriers », the register of the office. */
@RestController
@RequestMapping("/api/dated-papers")
@PreAuthorize("hasAuthority('PERM_LETTER_READ')")
public class DatedPaperController {

    private static final String WRITE = "hasAuthority('PERM_LETTER_READ') and hasAuthority('PERM_LETTER_WRITE')";

    private final DatedPapers papers;
    private final AppUserRepository users;

    public DatedPaperController(DatedPapers papers, AppUserRepository users) {
        this.papers = papers;
        this.users = users;
    }

    @GetMapping
    public DatedPapers.Page page(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) String kind, @RequestParam(required = false) String state, @RequestParam(required = false) String q,
                                 @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return papers.page(me(auth), new DatedPapers.Filter(projectId, kind, state, q), page, size);
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) String kind, @RequestParam(required = false) String state,
                                         @RequestParam(required = false) String q, Authentication auth) {
        return ExcelTable.file("papiers-a-renouveler.xlsx", papers.excel(me(auth), new DatedPapers.Filter(projectId, kind, state, q)));
    }

    @PostMapping
    @PreAuthorize(WRITE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void add(@RequestBody DatedPapers.Write body, Authentication auth) {
        papers.add(me(auth), body);
    }

    @PutMapping("/{id}")
    @PreAuthorize(WRITE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void change(@PathVariable UUID id, @RequestBody DatedPapers.Write body, Authentication auth) {
        papers.change(me(auth), id, body);
    }

    @PostMapping("/{id}/close")
    @PreAuthorize(WRITE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void close(@PathVariable UUID id, @RequestParam int version, Authentication auth) {
        papers.close(me(auth), id, version);
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
    }
}
