package tn.hydra.period;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** F8 « Clôtures » (D136): Direction closes a month, only the gérant re-opens it (reason required). */
@RestController
public class PeriodController {

    private final PeriodCloseService svc;

    public PeriodController(PeriodCloseService svc) {
        this.svc = svc;
    }

    @PreAuthorize("hasAuthority('PERM_PERIOD_CLOSE')")
    @GetMapping("/api/periods")
    public List<PeriodCloseService.MonthState> year(Authentication auth, @RequestParam int year,
                                                    @RequestParam(required = false) UUID projectId) {
        return svc.year(auth, year, projectId);
    }

    @PreAuthorize("hasAuthority('PERM_PERIOD_CLOSE')")
    @PostMapping("/api/periods/close")
    public PeriodCloseService.MonthState close(Authentication auth, @RequestBody PeriodCloseService.CloseRequest req) {
        return svc.close(auth, req);
    }

    @PreAuthorize("hasAuthority('PERM_PERIOD_REOPEN')")
    @PostMapping("/api/periods/reopen")
    public PeriodCloseService.MonthState reopen(Authentication auth, @RequestBody PeriodCloseService.ReopenRequest req) {
        return svc.reopen(auth, req);
    }
}
