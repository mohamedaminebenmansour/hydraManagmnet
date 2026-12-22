package tn.hydra.cash.dashboard;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** T73: the list « Chantiers » with what is wrong on each (SiteListQuery), and the same lines as Excel. Reads only. */
@RestController
@RequestMapping("/api/sites")
@PreAuthorize("hasAuthority('PERM_PROJECT_READ')")
public class SiteListController {

    private static final MediaType XLSX = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final SiteListQuery sites;

    public SiteListController(SiteListQuery sites) {
        this.sites = sites;
    }

    @GetMapping
    public SiteListQuery.Page list(Authentication auth, @RequestParam(required = false) String q, @RequestParam(required = false) String status,
                                   @RequestParam(required = false) String type, @RequestParam(required = false) String problem,
                                   @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return sites.list(auth, new SiteListQuery.Filter(q, status, type, problem), page, size);
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(Authentication auth, @RequestParam(required = false) String q, @RequestParam(required = false) String status,
                                         @RequestParam(required = false) String type, @RequestParam(required = false) String problem) {
        return ResponseEntity.ok().contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("chantiers.xlsx").build().toString())
                .body(sites.export(auth, new SiteListQuery.Filter(q, status, type, problem)));
    }
}
