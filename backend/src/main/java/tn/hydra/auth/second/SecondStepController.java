package tn.hydra.auth.second;

import jakarta.servlet.http.HttpSession;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.security.PasswordChangeRequiredFilter;

import java.util.UUID;

/**
 * T121 (docs/modules/user/connexion-deux-etapes.md §3).
 *   /api/me/second-step          mine: read, /start (password), /confirm, /codes, /stop (a code each)
 *   /api/second-step/rule        the company: who must, how long a device is known, who has it (the gérant)
 *   /api/second-step/people/{id}/reset   a lost phone (who manages the accounts)
 */
@RestController
public class SecondStepController {

    public record PasswordBody(String password) {}

    public record CodeBody(String code) {}

    private final SecondStepService steps;
    private final SecondStepRuleService rules;

    public SecondStepController(SecondStepService steps, SecondStepRuleService rules) {
        this.steps = steps;
        this.rules = rules;
    }

    @GetMapping("/api/me/second-step")
    @PreAuthorize("isAuthenticated()")
    public SecondStepService.State mine(Authentication auth) { return steps.state(auth); }

    @PostMapping("/api/me/second-step/start")
    @PreAuthorize("isAuthenticated()")
    public SecondStepService.Start start(@RequestBody PasswordBody body, Authentication auth) { return steps.start(auth, body.password()); }

    @PostMapping("/api/me/second-step/confirm")
    @PreAuthorize("isAuthenticated()")
    public SecondStepService.Codes confirm(@RequestBody CodeBody body, Authentication auth, HttpSession session) {
        SecondStepService.Codes codes = steps.confirm(auth, body.code());
        session.removeAttribute(PasswordChangeRequiredFilter.SECOND_STEP_FLAG);
        return codes;
    }

    @PostMapping("/api/me/second-step/codes")
    @PreAuthorize("isAuthenticated()")
    public SecondStepService.Codes codes(@RequestBody CodeBody body, Authentication auth) { return steps.renew(auth, body.code()); }

    @PostMapping("/api/me/second-step/stop")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void stop(@RequestBody CodeBody body, Authentication auth, HttpSession session) {
        steps.stop(auth, body.code());
        if (steps.state(auth).required()) session.setAttribute(PasswordChangeRequiredFilter.SECOND_STEP_FLAG, true);
    }

    @GetMapping("/api/second-step/rule")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    public SecondStepRuleService.Rule rule(Authentication auth) { return rules.read(auth); }

    @PutMapping("/api/second-step/rule")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    public SecondStepRuleService.Rule change(@RequestBody SecondStepRuleService.Change body, Authentication auth) { return rules.change(auth, body); }

    @PostMapping("/api/second-step/people/{id}/reset")
    @PreAuthorize("hasAuthority('PERM_USER_UPDATE')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void reset(@PathVariable UUID id, Authentication auth) { steps.reset(auth, id); }
}
