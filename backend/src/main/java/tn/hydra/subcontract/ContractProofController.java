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

import java.util.UUID;

/** T97 (docs/modules/subcontract/contrat-signe.md §5): the papers and conditions of one subcontract. HTTP only. */
@RestController
@RequestMapping("/api/subcontracts/{id}/proofs")
public class ContractProofController {

    private static final String WRITE = "hasAuthority('PERM_SUBCONTRACT_WRITE')";
    private static final String VALIDATE = "hasAuthority('PERM_SUBCONTRACT_VALIDATE')";

    private final ContractProofService proofs;
    private final ContractReady ready;
    private final SubcontractAccess access;

    public ContractProofController(ContractProofService proofs, SubcontractAccess access, ContractReady ready) {
        this.ready = ready;
        this.proofs = proofs;
        this.access = access;
    }

    public record UnsignBody(String reason, Integer version) {}

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_SUBCONTRACT_READ')")
    public ContractProofService.Page page(@PathVariable UUID id, Authentication auth) {
        return proofs.page(access.me(auth), id);
    }

    /** T42: what is missing before he works. */
    @GetMapping("/ready")
    @PreAuthorize("hasAuthority('PERM_SUBCONTRACT_READ')")
    public ContractReady.Ready ready(@PathVariable UUID id, Authentication auth) {
        return ready.read(access.me(auth), id);
    }

    @PutMapping
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> change(@PathVariable UUID id, @RequestBody ContractProofService.Change body, Authentication auth) {
        proofs.change(access.me(auth), id, body);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/sign")
    @PreAuthorize(VALIDATE)
    public ResponseEntity<Void> sign(@PathVariable UUID id, @RequestBody ContractProofService.SignRequest body, Authentication auth) {
        proofs.sign(access.me(auth), id, body);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/unsign")
    @PreAuthorize(VALIDATE)
    public ResponseEntity<Void> unsign(@PathVariable UUID id, @RequestBody UnsignBody body, Authentication auth) {
        proofs.unsign(access.me(auth), id, body.reason(), body.version());
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/file")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> file(@PathVariable UUID id, @RequestParam ContractProofService.Paper paper, @RequestParam MultipartFile file, Authentication auth) {
        proofs.scan(auth, access.me(auth), id, paper, file);
        return ResponseEntity.noContent().build();
    }
}
