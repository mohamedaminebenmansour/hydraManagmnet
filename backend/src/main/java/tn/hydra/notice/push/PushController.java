package tn.hydra.notice.push;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * T184 (docs/modules/platform/prevenu.md §4).
 *   GET         /api/notices/push               me: what this server can do, my devices
 *   POST        /api/notices/push/devices       yes on this browser
 *   DELETE      /api/notices/push/devices/{id}  no more on this one
 *   POST        /api/notices/push/here          is this browser still mine?
 *   POST        /api/notices/push/try           one notice to my devices
 *   GET, PUT    /api/notices/push/settings      the company: allowed, hours (the gérant)
 */
@RestController
@RequestMapping("/api/notices/push")
public class PushController {

    /** The device of this session: signing out deletes it (PT9). */
    public static final String SESSION = "HYDRA_PUSH_DEVICE";

    public record Address(String endpoint) {}

    private final PushService push;

    public PushController(PushService push) { this.push = push; }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public PushService.Mine mine(Authentication auth) { return push.mine(auth); }

    @PostMapping("/devices")
    @PreAuthorize("isAuthenticated()")
    public PushService.Mine yes(@RequestBody PushService.Browser body, Authentication auth, HttpServletRequest request) {
        remember(request, push.yes(auth, body, request.getHeader("User-Agent")));
        return push.mine(auth);
    }

    @DeleteMapping("/devices/{id}")
    @PreAuthorize("isAuthenticated()")
    public PushService.Mine remove(@PathVariable UUID id, Authentication auth) {
        push.remove(auth, id);
        return push.mine(auth);
    }

    @PostMapping("/here")
    @PreAuthorize("isAuthenticated()")
    public PushService.Here here(@RequestBody Address body, Authentication auth, HttpServletRequest request) {
        PushService.Here h = push.here(auth, body.endpoint());
        remember(request, h.device());
        return h;
    }

    @PostMapping("/try")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("isAuthenticated()")
    public void tryIt(Authentication auth) { push.tryIt(auth); }

    @GetMapping("/settings")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    public PushService.Settings settings(Authentication auth) { return push.settings(auth); }

    @PutMapping("/settings")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    public PushService.Settings change(@RequestBody PushService.Change body, Authentication auth) { return push.change(auth, body); }

    private static void remember(HttpServletRequest request, UUID device) {
        if (request.getSession(false) != null) request.getSession(false).setAttribute(SESSION, device);
    }
}
