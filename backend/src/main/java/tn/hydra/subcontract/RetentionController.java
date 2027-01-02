package tn.hydra.subcontract;

import java.util.List;
import java.util.UUID;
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
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.guard.ControlGate;

/**
 * T443 (docs/modules/subcontract/retenue-rendue.md): the retention is asked, then given back. SUBCONTRACT_VALIDATE everywhere; the gérant answers.
 *   PUT  /{id}/reception           a guarantee by its number, or taking the release back (receivedOn null)
 *   POST /{id}/reception/paper     the same with the PV or the guarantee as a file
 *   POST /reception/{ask}/confirm, /refuse, /withdraw
 */
@RestController
@RequestMapping("/api/subcontracts")
@PreAuthorize("hasAuthority('PERM_SUBCONTRACT_VALIDATE')")
public class RetentionController {

    private final RetentionService retention;
    private final SubcontractAccess access;

    public RetentionController(RetentionService retention, SubcontractAccess access) {
        this.retention = retention;
        this.access = access;
    }

    @GetMapping("/{id}/reception/points")
    public List<ControlGate.Point> beforeFreeing(@PathVariable UUID id, Authentication auth) { return retention.beforeFreeing(access.me(auth), id); }

    /** 204: given back, or taken back. 202: the gérant must confirm. */
    @PutMapping("/{id}/reception")
    public ResponseEntity<Void> release(@PathVariable UUID id, @RequestBody RetentionService.Release body, Authentication auth) {
        return ResponseEntity.status(retention.release(auth, access.me(auth), id, body, null).waiting() ? HttpStatus.ACCEPTED : HttpStatus.NO_CONTENT).build();
    }

    @PostMapping(value = "/{id}/reception/paper", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public RetentionService.Released releaseWithPaper(@PathVariable UUID id, @RequestPart("release") RetentionService.Release body, @RequestPart("paper") MultipartFile paper, Authentication auth) {
        return retention.release(auth, access.me(auth), id, body, paper);
    }

    @PostMapping("/reception/{ask}/confirm")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void confirm(@PathVariable UUID ask, Authentication auth) { retention.confirm(access.me(auth), ask); }

    public record No(String reason) {}

    @PostMapping("/reception/{ask}/refuse")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void refuse(@PathVariable UUID ask, @RequestBody No body, Authentication auth) { retention.refuse(access.me(auth), ask, body == null ? null : body.reason()); }

    @PostMapping("/reception/{ask}/withdraw")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(@PathVariable UUID ask, Authentication auth) { retention.withdraw(access.me(auth), ask); }
}
