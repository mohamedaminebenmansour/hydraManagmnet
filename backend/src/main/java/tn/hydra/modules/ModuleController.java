package tn.hydra.modules;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.exception.BadRequestException;
import tn.hydra.process.WaitingFor;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.util.List;

/**
 * T411: « Ce que nous utilisons ».
 *   GET /api/modules            each part of HYDRA, on or off, and what waits in it
 *   PUT /api/modules/{code}     {"enabled": false}
 */
@RestController
@RequestMapping("/api/modules")
@PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
public class ModuleController {

    public record Turn(Boolean enabled) {}

    private final Modules modules;
    private final WaitingFor waiting;
    private final AppUserRepository users;

    public ModuleController(Modules modules, WaitingFor waiting, AppUserRepository users) {
        this.modules = modules;
        this.waiting = waiting;
        this.users = users;
    }

    @GetMapping
    public List<Modules.Line> read(Authentication auth) { return of(me(auth)); }

    @PutMapping("/{code}")
    public List<Modules.Line> turn(@PathVariable String code, @RequestBody Turn body, Authentication auth) {
        if (body == null || body.enabled() == null) throw new BadRequestException("MODULE_STATE", "Dites « utilisé » ou « pas utilisé ».");
        AppUser me = me(auth);
        modules.turn(me.getOrgId(), me.getId(), code, body.enabled());
        return of(me);
    }

    private List<Modules.Line> of(AppUser me) { return modules.lines(me.getOrgId(), waiting.ofCompany(me)); }

    private AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(); }
}
