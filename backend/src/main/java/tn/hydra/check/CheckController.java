package tn.hydra.check;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** T38: page « Deux preuves ». Each control also asks for the right of its own proofs ({@link Check#permission()}). */
@RestController
@RequestMapping("/api/checks")
public class CheckController {

    private final CheckQuery query;

    public CheckController(CheckQuery query) {
        this.query = query;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    public List<CheckQuery.Summary> summaries(@RequestParam(defaultValue = "false") boolean all, Authentication auth) {
        return query.summaries(query.me(auth), all);
    }

    @GetMapping("/{code}")
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    public CheckQuery.Page page(@PathVariable String code, @RequestParam(required = false) String status, @RequestParam(required = false) UUID projectId,
                                @RequestParam(required = false) String q, @RequestParam(required = false) String period,
                                @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return query.page(query.me(auth), code, filter(status, projectId, q, period), page, size);
    }

    @GetMapping("/{code}/line")
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    public CheckQuery.Detail line(@PathVariable String code, @RequestParam String key, Authentication auth) {
        return query.detail(query.me(auth), code, key);
    }

    @GetMapping("/{code}/export")
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    public ResponseEntity<byte[]> export(@PathVariable String code, @RequestParam(required = false) String status, @RequestParam(required = false) UUID projectId,
                                         @RequestParam(required = false) String q, @RequestParam(required = false) String period, Authentication auth) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("deux-preuves.xlsx").build().toString())
                .body(query.export(query.me(auth), code, filter(status, projectId, q, period)));
    }

    private static CheckQuery.Filter filter(String status, UUID projectId, String q, String period) {
        return new CheckQuery.Filter(status, projectId, q, "ALL".equals(period));
    }
}
