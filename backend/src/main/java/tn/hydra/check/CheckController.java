package tn.hydra.check;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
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
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** T38: page « Deux preuves ». Each control also asks for the right of its own proofs ({@link Check#permission()}). */
@RestController
@RequestMapping("/api/checks")
public class CheckController {

    /** gap: the gap the person read; another one now is refused. */
    public record Accept(String key, BigDecimal gap, String reason) {}

    private final CheckQuery query;
    private final CheckRules rules;

    CheckController(CheckQuery query, CheckRules rules) {
        this.query = query;
        this.rules = rules;
    }

    @GetMapping("/settings")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    public List<CheckRules.Rule> settings(Authentication auth) {
        return rules.read(query.me(auth).getOrgId());
    }

    @PutMapping("/settings")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    public List<CheckRules.Rule> change(@RequestBody List<CheckRules.Rule> body, Authentication auth) {
        return rules.change(query.me(auth), body);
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

    @PostMapping("/{code}/decisions")
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void accept(@PathVariable String code, @RequestBody Accept body, Authentication auth) {
        query.accept(query.me(auth), code, body.key(), body.gap(), body.reason());
    }

    /** The decision is cancelled, never deleted. */
    @DeleteMapping("/{code}/decisions/{id}")
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void cancel(@PathVariable String code, @PathVariable UUID id, Authentication auth) {
        query.cancel(query.me(auth), code, id);
    }

    private static CheckQuery.Filter filter(String status, UUID projectId, String q, String period) {
        return new CheckQuery.Filter(status, projectId, q, "ALL".equals(period));
    }
}
