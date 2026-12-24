package tn.hydra.mobile;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * T128 (docs/modules/terrain-mobile.md §0, SV2): GET /api/mobile/start, what the app needs when it opens. The rights are
 * those of this moment. serverTime lets the phone see that its own clock is wrong.
 */
@RestController
public class MobileStart {

    private static final String RIGHT = "PERM_";

    public record Start(UUID personId, String personName, List<String> rights, Instant serverTime) {}

    private final AppUserRepository users;

    public MobileStart(AppUserRepository users) { this.users = users; }

    @GetMapping("/api/mobile/start")
    @PreAuthorize("isAuthenticated()")
    public Start start(Authentication auth) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        List<String> rights = auth.getAuthorities().stream().map(GrantedAuthority::getAuthority)
                .filter(a -> a.startsWith(RIGHT)).map(a -> a.substring(RIGHT.length())).sorted().toList();
        return new Start(me.getId(), me.getFullName(), rights, Instant.now());
    }
}
