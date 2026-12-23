package tn.hydra.quality;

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
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T96 (docs/modules/market/preuves-avant-facturation.md §5). HTTP only.
 *   GET  /api/quality/tests?projectId=   articles, tests asked, reports
 *   PUT  /api/quality/needs?projectId=   the tests an article needs
 *   POST /api/quality/tests              a report · POST …/{id}/file its scan · POST …/{id}/cancel
 */
@RestController
@RequestMapping("/api/quality")
public class QualityTestController {

    private static final String WRITE = "hasAnyAuthority('PERM_MARKET_WRITE', 'PERM_FIELD_CHECK')";

    private final QualityTests tests;
    private final AppUserRepository users;

    public QualityTestController(QualityTests tests, AppUserRepository users) {
        this.tests = tests;
        this.users = users;
    }

    public record ReasonBody(String reason) {}

    @GetMapping("/tests")
    @PreAuthorize("hasAnyAuthority('PERM_MARKET_READ', 'PERM_MARKET_WRITE', 'PERM_FIELD_CHECK')")
    public QualityTests.Page page(@RequestParam UUID projectId, Authentication auth) {
        return tests.page(me(auth), projectId);
    }

    @PutMapping("/needs")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> say(@RequestParam UUID projectId, @RequestBody List<QualityTests.NeedChange> body, Authentication auth) {
        tests.say(me(auth), projectId, body);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/tests")
    @PreAuthorize(WRITE)
    public Map<String, UUID> record(@RequestBody QualityTests.ReportRequest body, Authentication auth) {
        return Map.of("id", tests.record(me(auth), body));
    }

    @PostMapping("/tests/{id}/file")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> file(@PathVariable UUID id, @RequestParam MultipartFile file, Authentication auth) {
        tests.scan(auth, me(auth), id, file);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/tests/{id}/cancel")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> cancel(@PathVariable UUID id, @RequestBody ReasonBody body, Authentication auth) {
        tests.cancel(me(auth), id, body.reason());
        return ResponseEntity.noContent().build();
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
    }
}
