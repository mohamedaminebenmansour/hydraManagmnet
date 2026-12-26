package tn.hydra.subcontract;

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

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

/** T177 (docs/modules/subcontract/contrat-faits.md §6): what the signed paper says. HTTP only. */
@RestController
@RequestMapping("/api/subcontracts/{id}/facts")
public class FactController {

    private static final String WRITE = "hasAuthority('PERM_SUBCONTRACT_WRITE')";
    private static final String VALIDATE = "hasAuthority('PERM_SUBCONTRACT_VALIDATE')";

    private final FactService facts;
    private final SubcontractAccess access;

    public FactController(FactService facts, SubcontractAccess access) {
        this.facts = facts;
        this.access = access;
    }

    public record DayBody(LocalDate day) {}

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_SUBCONTRACT_READ')")
    public FactService.Page page(@PathVariable UUID id, Authentication auth) {
        return facts.page(access.me(auth), id);
    }

    @PutMapping
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> save(@PathVariable UUID id, @RequestBody FactService.Change body, Authentication auth) {
        facts.save(access.me(auth), id, body);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/read")
    @PreAuthorize(VALIDATE)
    public ResponseEntity<Void> read(@PathVariable UUID id, @RequestBody FactService.ReadRequest body, Authentication auth) {
        facts.read(access.me(auth), id, body);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/{fact}/correct")
    @PreAuthorize(VALIDATE)
    public ResponseEntity<Void> correct(@PathVariable UUID id, @PathVariable UUID fact, @RequestBody FactService.Correction body, Authentication auth) {
        facts.correct(access.me(auth), id, fact, body);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/amendment")
    @PreAuthorize(VALIDATE)
    public Map<String, UUID> amend(@PathVariable UUID id, @RequestBody FactService.AmendmentRequest body, Authentication auth) {
        return Map.of("id", facts.amend(access.me(auth), id, body));
    }

    @PostMapping("/amendment/{amendment}/file")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> paper(@PathVariable UUID id, @PathVariable UUID amendment, @RequestParam MultipartFile file, Authentication auth) {
        facts.amendmentPaper(auth, access.me(auth), id, amendment, file);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/order")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> order(@PathVariable UUID id, @RequestBody DayBody body, Authentication auth) {
        facts.order(access.me(auth), id, body.day());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/days")
    @PreAuthorize(WRITE)
    public Map<String, UUID> addDays(@PathVariable UUID id, @RequestBody FactService.DaysRequest body, Authentication auth) {
        return Map.of("id", facts.addDays(access.me(auth), id, body));
    }

    @PostMapping("/days/{days}/decide")
    @PreAuthorize(VALIDATE)
    public ResponseEntity<Void> decideDays(@PathVariable UUID id, @PathVariable UUID days, @RequestBody FactService.DecideRequest body, Authentication auth) {
        facts.decideDays(access.me(auth), id, days, body);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/late")
    @PreAuthorize(VALIDATE)
    public ResponseEntity<Void> late(@PathVariable UUID id, Authentication auth) {
        facts.proposeLate(access.me(auth), id);
        return ResponseEntity.noContent().build();
    }
}
