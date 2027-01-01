package tn.hydra.report;

import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.common.ExcelTable;
import tn.hydra.field.ReportPeriod;
import tn.hydra.field.SiteEntryQuery;

import java.util.List;
import java.util.UUID;

/** T376 « Rapport »: of a day (period=2026-03-10), of a week (period=semaine-2026-03-10) or of a month (period=2026-03). Read only, own chantiers. */
@RestController
@RequestMapping("/api/site-days")
@PreAuthorize("hasAuthority('PERM_SITE_DAY_READ')")
public class SiteReportController {

    private final SiteReport reports;
    private final SiteEntryQuery people;

    private final ReportColumns columns;

    public SiteReportController(SiteReport reports, SiteEntryQuery people, ReportColumns columns) {
        this.columns = columns;
        this.reports = reports;
        this.people = people;
    }

    /** T245 « Rapport du mois »: the same reading as period=2026-03. */
    @GetMapping("/month")
    public SiteReport.Report month(@RequestParam UUID projectId, @RequestParam String month, Authentication auth) { return reports.read(auth, people.me(auth), projectId, ReportPeriod.ofMonth(month)); }

    @GetMapping("/report")
    public SiteReport.Report page(@RequestParam UUID projectId, @RequestParam String period, Authentication auth) { return reports.read(auth, people.me(auth), projectId, ReportPeriod.of(period)); }

    @GetMapping("/report/pdf")
    public ResponseEntity<byte[]> pdf(@RequestParam UUID projectId, @RequestParam String period, Authentication auth) {
        ReportPeriod p = ReportPeriod.of(period);
        byte[] body = reports.pdf(auth, people.me(auth), projectId, p);
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).cacheControl(CacheControl.noStore()).header("Content-Disposition", "inline; filename=\"" + name(p) + ".pdf\"").body(body);
    }

    @GetMapping("/report/excel")
    public ResponseEntity<byte[]> excel(@RequestParam UUID projectId, @RequestParam String period, Authentication auth) {
        ReportPeriod p = ReportPeriod.of(period);
        return ExcelTable.file(name(p) + ".xlsx", reports.excel(auth, people.me(auth), projectId, p));
    }

    /** T377: the columns of the company. Everybody reads them on the report; only who keeps the settings changes them. */
    @GetMapping("/report/columns")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    public ReportColumns.Setting columns(Authentication auth) { return columns.of(people.me(auth).getOrgId()); }

    @PutMapping("/report/columns")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    public ReportColumns.Setting change(@RequestBody List<ReportColumns.Column> body, Authentication auth) { return columns.change(people.me(auth), body); }

    private static String name(ReportPeriod p) { return "rapport-" + (ReportPeriod.WEEK.equals(p.kind()) ? "semaine-" : "") + (ReportPeriod.MONTH.equals(p.kind()) ? p.from().toString().substring(0, 7) : p.from().toString()); }
}
