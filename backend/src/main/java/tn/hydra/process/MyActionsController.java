package tn.hydra.process;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.common.ExcelTable;

import java.util.Map;

/**
 * F7 « Mes actions » (doc 36 NOT-B): everyone's worklist, and the bell count. Every signed-in user has one;
 * what it holds is decided in {@link MyActionsService} (role, chantier, substitute; never one's own request).
 */
@RestController
public class MyActionsController {

    private final MyActionsService svc;
    private final DecisionQuery decisions;
    private final DecisionService decide;

    public MyActionsController(MyActionsService svc, DecisionQuery decisions, DecisionService decide) {
        this.svc = svc;
        this.decisions = decisions;
        this.decide = decide;
    }

    /** T69: the payments and orders waiting for me, with what is needed to decide in the line. */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/api/my-actions/decisions")
    public DecisionQuery.DecisionPage decisions(Authentication auth, @RequestParam(required = false) String type,
                                                @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size) {
        return decisions.page(auth, type, page, size);
    }

    /** T69: several visas in one click; who may give each one is checked by the approval itself. */
    @PreAuthorize("isAuthenticated()")
    @PostMapping("/api/my-actions/decisions/approve")
    public DecisionService.Result approve(Authentication auth, @RequestBody DecisionService.Request req) {
        return decide.approve(auth, req);
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/api/my-actions")
    public MyActionsService.ActionPage list(Authentication auth,
                                            @RequestParam(defaultValue = "TODO") String tab,
                                            @RequestParam(required = false) String q,
                                            @RequestParam(required = false) String type,
                                            @RequestParam(required = false) String family,
                                            @RequestParam(defaultValue = "false") boolean others,
                                            @RequestParam(defaultValue = "0") int page,
                                            @RequestParam(defaultValue = "50") int size) {
        return svc.list(auth, new MyActionsService.Filter(tab, q, type, family, others), page, size);
    }

    /** T289: the same list in Excel, for the person who reads it. */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/api/my-actions/export")
    public ResponseEntity<byte[]> export(Authentication auth, @RequestParam(defaultValue = "TODO") String tab, @RequestParam(required = false) String q,
                                         @RequestParam(required = false) String type, @RequestParam(required = false) String family) {
        return ExcelTable.file("mes-actions.xlsx", svc.export(auth, new MyActionsService.Filter(tab, q, type, family, false)));
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/api/my-actions/count")
    public Map<String, Long> count(Authentication auth) {
        return Map.of("todo", svc.count(auth));
    }
}
