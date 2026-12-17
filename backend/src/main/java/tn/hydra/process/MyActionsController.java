package tn.hydra.process;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * F7 « Mes actions » (doc 36 NOT-B): everyone's worklist, and the bell count. Every signed-in user has one;
 * what it holds is decided in {@link MyActionsService} (role, chantier, substitute; never one's own request).
 */
@RestController
public class MyActionsController {

    private final MyActionsService svc;

    public MyActionsController(MyActionsService svc) {
        this.svc = svc;
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/api/my-actions")
    public MyActionsService.ActionPage list(Authentication auth,
                                            @RequestParam(defaultValue = "TODO") String tab,
                                            @RequestParam(required = false) String q,
                                            @RequestParam(required = false) String type,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "50") int size) {
        return svc.list(auth, tab, q, type, page, size);
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/api/my-actions/count")
    public Map<String, Long> count(Authentication auth) {
        return Map.of("todo", svc.count(auth));
    }
}
