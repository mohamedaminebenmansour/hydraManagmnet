package tn.hydra.subcontract;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.UUID;

/**
 * T179 (docs/modules/subcontract/modele-de-contrat.md): the contract texts of the company. HTTP only.
 *   GET  /api/contract-models                     the models, the languages, the words between braces
 *   POST /api/contract-models                     a new model
 *   PUT  /api/contract-models/{id}                a new version of it
 *   POST /api/contract-models/{id}/active         propose it, or not any more
 *   POST /api/contract-models/{id}/read-by-lawyer the lawyer read this version
 *   PUT  /api/contract-models/settings            language, and which text counts
 */
@RestController
@RequestMapping("/api/contract-models")
public class ContractModelController {

    public record ActiveRequest(boolean active) {}

    public record LawyerRequest(LocalDate on, Integer number) {}

    private static final String READ = "hasAuthority('PERM_SUBCONTRACT_READ')", VALIDATE = "hasAuthority('PERM_SUBCONTRACT_VALIDATE')";

    private final ContractModels models;
    private final SubcontractAccess access;

    public ContractModelController(ContractModels models, SubcontractAccess access) {
        this.models = models;
        this.access = access;
    }

    @GetMapping
    @PreAuthorize(READ)
    public ContractModels.Page page(Authentication auth) { return models.page(access.me(auth)); }

    @PostMapping
    @PreAuthorize(VALIDATE)
    public ContractModels.Page add(Authentication auth, @RequestBody ContractModels.SaveRequest r) {
        models.save(access.me(auth), null, r);
        return page(auth);
    }

    @PutMapping("/{id}")
    @PreAuthorize(VALIDATE)
    public ContractModels.Page save(Authentication auth, @PathVariable UUID id, @RequestBody ContractModels.SaveRequest r) {
        models.save(access.me(auth), id, r);
        return page(auth);
    }

    @PostMapping("/{id}/active")
    @PreAuthorize(VALIDATE)
    public ContractModels.Page active(Authentication auth, @PathVariable UUID id, @RequestBody ActiveRequest r) {
        models.active(access.me(auth), id, r.active());
        return page(auth);
    }

    @PostMapping("/{id}/read-by-lawyer")
    @PreAuthorize(VALIDATE)
    public ContractModels.Page lawyer(Authentication auth, @PathVariable UUID id, @RequestBody LawyerRequest r) {
        models.lawyer(access.me(auth), id, r.on(), r.number());
        return page(auth);
    }

    @PutMapping("/settings")
    @PreAuthorize(VALIDATE)
    public ContractModels.Page setting(Authentication auth, @RequestBody ContractModels.Setting s) {
        models.setting(access.me(auth), s);
        return page(auth);
    }
}
