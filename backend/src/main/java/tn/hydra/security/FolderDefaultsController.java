package tn.hydra.security;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.util.List;

/**
 * The tab « Dossiers » of « Entreprise » (docs/modules/document/acces-dossiers.md). HTTP only.
 *   GET    /api/folder-defaults          each folder, who opens it, the roles of the company
 *   PUT    /api/folder-defaults/{code}   the company chooses who opens it
 *   DELETE /api/folder-defaults/{code}   back to the values of HYDRA
 */
@RestController
@RequestMapping("/api/folder-defaults")
@PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
public class FolderDefaultsController {

    private final FolderDefaults defaults;
    private final AppUserRepository users;

    public FolderDefaultsController(FolderDefaults defaults, AppUserRepository users) {
        this.defaults = defaults;
        this.users = users;
    }

    public record Choice(List<FolderDefaults.Rights> rights) {}

    @GetMapping
    public FolderDefaults.Page page(Authentication auth) {
        return defaults.page(me(auth).getOrgId());
    }

    @PutMapping("/{code}")
    public FolderDefaults.Page change(@PathVariable String code, @RequestBody Choice body, Authentication auth) {
        AppUser me = me(auth);
        defaults.change(me, code, body.rights());
        return defaults.page(me.getOrgId());
    }

    @DeleteMapping("/{code}")
    public FolderDefaults.Page reset(@PathVariable String code, Authentication auth) {
        AppUser me = me(auth);
        defaults.reset(me, code);
        return defaults.page(me.getOrgId());
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow();
    }
}
