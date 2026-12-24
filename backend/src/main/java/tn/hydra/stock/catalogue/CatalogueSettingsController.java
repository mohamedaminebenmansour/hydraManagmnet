package tn.hydra.stock.catalogue;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.util.List;
import java.util.UUID;

/** T136 « Articles → Réglages »: the families and characteristics of the company. Every writing answers with all of them. */
@RestController
@RequestMapping("/api/item-settings/families")
@PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
public class CatalogueSettingsController {

    private final CatalogueSettings settings;
    private final Families families;
    private final AppUserRepository users;

    public CatalogueSettingsController(CatalogueSettings settings, Families families, AppUserRepository users) {
        this.settings = settings;
        this.families = families;
        this.users = users;
    }

    @GetMapping
    public List<Family> all(Authentication auth) { return families.open(me(auth).getOrgId()); }

    @PostMapping
    public List<Family> add(@RequestBody CatalogueSettings.Draft body, Authentication auth) {
        settings.add(me(auth), body);
        return all(auth);
    }

    /** What the change would touch, before it is written. */
    @PostMapping("/{id}/look")
    public CatalogueSettings.Impact look(@PathVariable UUID id, @RequestBody CatalogueSettings.Draft body, Authentication auth) { return settings.look(me(auth), id, body); }

    @PutMapping("/{id}")
    public List<Family> save(@PathVariable UUID id, @RequestBody CatalogueSettings.Draft body, Authentication auth) {
        settings.save(me(auth), id, body);
        return all(auth);
    }

    private AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user")); }
}
