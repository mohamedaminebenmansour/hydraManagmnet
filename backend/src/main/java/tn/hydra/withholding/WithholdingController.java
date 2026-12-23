package tn.hydra.withholding;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.time.YearMonth;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * T101, T102 (docs/modules/cash/retenue-a-la-source.md §5). HTTP only.
 *   GET    /api/withholdings                          the months, the payments with a tax withheld, the certificates to give
 *   GET    /api/withholdings/export?month=&state=&q=   the same lines in Excel
 *   GET    /api/withholdings/payments/{id}             the tax kept on one payment (its page, its visa); 204 when there is none
 *   GET    /api/withholdings/{month}/candidates        payments that may be the one to the State
 *   POST   /api/withholdings/{month}/settlements       this payment paid this month
 *   DELETE /api/withholdings/settlements/{id}
 *   POST   /api/withholdings/certificates              certificate made, with its number
 *   POST   /api/withholdings/certificates/{id}/cancel
 */
@RestController
@RequestMapping("/api/withholdings")
public class WithholdingController {

    private static final String READ = "hasAuthority('PERM_BANK_READ')";
    private static final String WRITE = "hasAuthority('PERM_BANK_READ') and hasAuthority('PERM_CASH_SUBMIT')";

    private final WithholdingQuery query;
    private final WithholdingService service;
    private final WithholdingExport export;
    private final AppUserRepository users;

    public WithholdingController(WithholdingQuery query, WithholdingService service, WithholdingExport export, AppUserRepository users) {
        this.query = query;
        this.service = service;
        this.export = export;
        this.users = users;
    }

    @GetMapping
    @PreAuthorize(READ)
    public WithholdingQuery.Register read(Authentication auth) {
        return query.register(me(auth).getOrgId());
    }

    @GetMapping("/export")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> export(@RequestParam(required = false) String month, @RequestParam(required = false) String state, @RequestParam(required = false) String q, Authentication auth) {
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"retenues-a-la-source.xlsx\"")
                .header("Content-Type", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet").body(export.write(me(auth).getOrgId(), month, state, q));
    }

    @GetMapping("/payments/{id}")
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    public ResponseEntity<WithholdingQuery.OnPayment> onPayment(@PathVariable UUID id, Authentication auth) {
        WithholdingQuery.OnPayment tax = query.onPayment(me(auth), id);
        return tax == null ? ResponseEntity.noContent().build() : ResponseEntity.ok(tax);
    }

    @GetMapping("/{month}/candidates")
    @PreAuthorize(WRITE)
    public List<WithholdingQuery.Candidate> candidates(@PathVariable YearMonth month, Authentication auth) {
        return query.candidates(me(auth).getOrgId(), month);
    }

    @PostMapping("/{month}/settlements")
    @PreAuthorize(WRITE)
    public Map<String, UUID> settle(@PathVariable YearMonth month, @RequestBody WithholdingService.Settle body, Authentication auth) {
        return Map.of("id", service.settle(me(auth), month, body));
    }

    @DeleteMapping("/settlements/{id}")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> unsettle(@PathVariable UUID id, Authentication auth) {
        service.unsettle(me(auth), id);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/certificates")
    @PreAuthorize(WRITE)
    public Map<String, UUID> certify(@RequestBody WithholdingService.Certify body, Authentication auth) {
        return Map.of("id", service.certify(me(auth), body));
    }

    @PostMapping("/certificates/{id}/cancel")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> cancel(@PathVariable UUID id, @RequestBody WithholdingService.Cancel body, Authentication auth) {
        service.cancel(me(auth), id, body);
        return ResponseEntity.noContent().build();
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }
}
