package tn.hydra.period;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** F8 « Clôtures » (D136): Direction closes a month, only the gérant re-opens it (reason required). */
@RestController
public class PeriodController {

    private final PeriodCloseService svc;
    private final MonthReviewService reviews;
    private final MonthCompare compare;
    private final AccountantMonth accountant;

    public PeriodController(PeriodCloseService svc, MonthReviewService reviews, MonthCompare compare, AccountantMonth accountant) {
        this.accountant = accountant;
        this.compare = compare;
        this.reviews = reviews;
        this.svc = svc;
    }

    @PreAuthorize("hasAuthority('PERM_PERIOD_CLOSE')")
    @GetMapping("/api/periods")
    public List<PeriodCloseService.MonthState> year(Authentication auth, @RequestParam int year,
                                                    @RequestParam(required = false) UUID projectId) {
        return svc.year(auth, year, projectId);
    }

    /** V1.6: « Valider le mois ». It shows balances, so it also needs the right to read the treasury. */
    @PreAuthorize("hasAuthority('PERM_PERIOD_CLOSE') and hasAuthority('PERM_CASH_READ')")
    @GetMapping("/api/periods/review")
    public MonthReviewService.MonthReview review(Authentication auth, @RequestParam String month,
                                                 @RequestParam(required = false) UUID projectId) {
        return reviews.review(auth, month, projectId);
    }

    @PreAuthorize("hasAuthority('PERM_PERIOD_CLOSE') and hasAuthority('PERM_CASH_READ')")
    @GetMapping("/api/periods/review/export")
    public ResponseEntity<byte[]> export(Authentication auth, @RequestParam String month,
                                         @RequestParam(required = false) UUID projectId) {
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"cloture.xlsx\"")
                .body(reviews.export(auth, month, projectId));
    }

    /** T160: the totals of the office's Excel beside ours. */
    @PreAuthorize("hasAuthority('PERM_PERIOD_CLOSE') and hasAuthority('PERM_CASH_READ')")
    @GetMapping("/api/periods/compare")
    public MonthCompare.Page compare(Authentication auth, @RequestParam String month) { return compare.page(auth, month); }

    @PreAuthorize("hasAuthority('PERM_PERIOD_CLOSE') and hasAuthority('PERM_CASH_READ')")
    @PutMapping("/api/periods/compare")
    public MonthCompare.Page saveCompare(Authentication auth, @RequestBody MonthCompare.SaveRequest body) { return compare.save(auth, body); }

    /** T207: when the last file of this month was made, what changed since, and what the accountant will ask for. */
    @PreAuthorize("hasAuthority('PERM_PERIOD_CLOSE') and hasAuthority('PERM_CASH_READ')")
    @GetMapping("/api/periods/accountant")
    public AccountantMonth.Known accountant(Authentication auth, @RequestParam String month) { return accountant.known(auth, month); }

    /** T207: the month in one file. The browser saves it while the server makes it. */
    @PreAuthorize("hasAuthority('PERM_PERIOD_CLOSE') and hasAuthority('PERM_CASH_READ')")
    @GetMapping("/api/periods/accountant/file")
    public void accountantFile(Authentication auth, @RequestParam String month, HttpServletResponse response) {
        accountant.write(auth, month, name -> {
            response.setContentType("application/zip");
            response.setHeader(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + ".zip\"");
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
            return response.getOutputStream();
        });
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
