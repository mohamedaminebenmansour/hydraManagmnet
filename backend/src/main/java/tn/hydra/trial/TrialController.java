package tn.hydra.trial;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.UUID;

/** T189 (docs/modules/trial/spec.md §4): « L'essai » of one chantier, its limits, and the state of the Arabic sheets. The gérant is asked by the service. HTTP only. */
@RestController
@RequestMapping("/api/trial")
public class TrialController {

    public record Read(boolean read) {}

    private final TrialQuery trial;
    private final TrialSettings settings;

    public TrialController(TrialQuery trial, TrialSettings settings) {
        this.trial = trial;
        this.settings = settings;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    public TrialQuery.Page page(@RequestParam UUID projectId, @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, Authentication auth) { return trial.page(auth, projectId, from, to); }

    @PutMapping("/limits")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void limits(@RequestBody TrialSettings.Limits body, Authentication auth) { settings.change(trial.gerant(auth), body); }

    @GetMapping("/arabic")
    @PreAuthorize("isAuthenticated()")
    @Transactional(readOnly = true)
    public TrialSettings.Arabic arabic(Authentication auth) { return settings.arabic(trial.me(auth).getOrgId()); }

    @PutMapping("/arabic")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void arabic(@RequestBody Read body, Authentication auth) { settings.arabic(trial.gerant(auth), body.read()); }
}
