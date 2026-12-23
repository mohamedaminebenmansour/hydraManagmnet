package tn.hydra.project.start;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** T62: « Dossier de départ » of a chantier (docs/modules/project/dossier-de-depart.md). The right of each line is checked by SiteStartService. */
@RestController
@RequestMapping("/api/projects/{projectId}/start")
@PreAuthorize("hasAuthority('PERM_PROJECT_READ')")
public class SiteStartController {

    public record SkipRequest(String reason) {}

    private final SiteStartService service;

    public SiteStartController(SiteStartService service) {
        this.service = service;
    }

    @GetMapping
    public SiteStartService.StartFile read(@PathVariable UUID projectId, Authentication auth) {
        return service.read(auth, projectId);
    }

    @PutMapping("/{item}/skip")
    public SiteStartService.StartFile skip(@PathVariable UUID projectId, @PathVariable StartItem item, @RequestBody SkipRequest body, Authentication auth) {
        return service.skip(auth, projectId, item, body.reason());
    }

    @DeleteMapping("/{item}/skip")
    public SiteStartService.StartFile restore(@PathVariable UUID projectId, @PathVariable StartItem item, Authentication auth) {
        return service.restore(auth, projectId, item);
    }
}
