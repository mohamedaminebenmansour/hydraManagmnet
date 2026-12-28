package tn.hydra.process.run;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** T336: the window « Désactiver le compte » reads it, beside the money the person holds ({@code /api/users/{id}/held}). */
@RestController
@RequestMapping("/api/work-left/{person}")
@PreAuthorize("hasAuthority('PERM_USER_DEACTIVATE')")
public class WorkLeftController {

    public record Give(UUID toUserId) {}

    private final WorkLeft work;

    public WorkLeftController(WorkLeft work) { this.work = work; }

    @GetMapping
    public WorkLeft.Left of(@PathVariable UUID person, Authentication auth) { return work.of(auth, person); }

    /** The gérant only. It gives what this person may do, and answers what is left. */
    @PostMapping("/give")
    public WorkLeft.Left give(@PathVariable UUID person, @RequestBody(required = false) Give body, Authentication auth) { return work.give(auth, person, body == null ? null : body.toUserId()); }
}
