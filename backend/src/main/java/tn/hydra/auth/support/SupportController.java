package tn.hydra.auth.support;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** T201: « Entreprise > Support ». The right opens the page; the service lets only the gérant through (PS1). */
@RestController
@RequestMapping("/api/company/support")
@PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
public class SupportController {

    private final SupportAccess service;

    SupportController(SupportAccess service) { this.service = service; }

    @GetMapping
    public SupportAccess.Page page(Authentication auth) { return service.page(auth); }

    @PostMapping
    public SupportAccess.Opened open(@RequestBody SupportAccess.Ask ask, Authentication auth) { return service.open(auth, ask); }

    @PostMapping("/{id}/close")
    public void close(@PathVariable UUID id, Authentication auth) { service.close(auth, id); }
}
