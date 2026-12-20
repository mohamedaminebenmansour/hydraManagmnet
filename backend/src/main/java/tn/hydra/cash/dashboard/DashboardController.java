package tn.hydra.cash.dashboard;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * T30 (docs/modules/cash/tableaux-de-bord.md §5): the dashboards. Every route only reads.
 *   GET /api/cash/insight/dashboard                 the company: sentence, figures, decisions, chantiers
 *   GET /api/cash/insight/dashboard/sites/export    the chantiers as Excel
 *   GET /api/cash/insight/dashboard/monday.pdf      the Monday summary
 *   GET /api/cash/insight/dashboard/projects/{id}   one chantier, each figure by its right
 */
@RestController
@RequestMapping("/api/cash/insight/dashboard")
public class DashboardController {

    private static final String COMPANY = "hasAuthority('PERM_BANK_READ') and hasAuthority('PERM_CASH_READ')";
    private static final MediaType XLSX = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final CompanyDashboardQuery company;
    private final SiteDashboardQuery sites;

    public DashboardController(CompanyDashboardQuery company, SiteDashboardQuery sites) {
        this.company = company;
        this.sites = sites;
    }

    @GetMapping
    @PreAuthorize(COMPANY)
    public CompanyDashboardQuery.Company read(Authentication auth) {
        return company.read(auth);
    }

    @GetMapping("/sites/export")
    @PreAuthorize(COMPANY)
    public ResponseEntity<byte[]> export(Authentication auth) {
        return ResponseEntity.ok().contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("chantiers.xlsx").build().toString())
                .body(company.exportSites(auth));
    }

    @GetMapping("/monday.pdf")
    @PreAuthorize(COMPANY)
    public ResponseEntity<byte[]> monday(Authentication auth) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline().filename("recap-semaine.pdf").build().toString())
                .body(company.monday(auth));
    }

    @GetMapping("/projects/{id}")
    @PreAuthorize("hasAuthority('PERM_PROJECT_READ')")
    public SiteDashboardQuery.Board site(@PathVariable UUID id, Authentication auth) {
        return sites.read(auth, id);
    }
}
