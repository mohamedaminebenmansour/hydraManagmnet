package tn.hydra.security;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.user.AppUser;

import java.util.List;

/**
 * The tab « Dossiers » of « Entreprise » (docs/modules/document/acces-dossiers.md). HTTP only.
 *   GET    /api/folder-defaults          each folder, who opens it, the roles of the company
 *   PUT    /api/folder-defaults/{code}   the company chooses who opens it
 *   DELETE /api/folder-defaults/{code}   back to the values of HYDRA
 *   POST   /api/folder-defaults/edition  T303: the gérant accepts or refuses the new values of HYDRA
 */
@RestController
@RequestMapping("/api/folder-defaults")
@PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
public class FolderDefaultsController {

    private final FolderDefaults defaults;
    private final OwnerDoor door;

    public FolderDefaultsController(FolderDefaults defaults, OwnerDoor door) {
        this.defaults = defaults;
        this.door = door;
    }

    public record Choice(List<FolderDefaults.Rights> rights) {}

    @GetMapping
    public FolderDefaults.Page page(Authentication auth) {
        return defaults.page(defaults.me(auth));
    }

    @PutMapping("/{code}")
    public FolderDefaults.Page change(@PathVariable String code, @RequestBody Choice body, Authentication auth) {
        AppUser me = defaults.me(auth);
        defaults.change(me, code, body.rights());
        return defaults.page(me);
    }

    public record Answer(boolean yes) {}

    @PostMapping("/edition")
    public FolderDefaults.Page answer(@RequestBody Answer body, Authentication auth) {
        AppUser gerant = door.owner(auth);
        defaults.answer(gerant, body.yes());
        return defaults.page(gerant);
    }

    @DeleteMapping("/{code}")
    public FolderDefaults.Page reset(@PathVariable String code, Authentication auth) {
        AppUser me = defaults.me(auth);
        defaults.reset(me, code);
        return defaults.page(me);
    }
}
