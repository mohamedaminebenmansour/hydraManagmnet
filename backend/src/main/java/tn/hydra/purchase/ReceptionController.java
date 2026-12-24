package tn.hydra.purchase;

import org.springframework.format.annotation.DateTimeFormat;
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

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** T74: the list « Réceptions », its Excel file, and the deliveries that should have arrived. Reads only; a reception is written by BonLivraisonController. */
@RestController
@RequestMapping("/api/receptions")
public class ReceptionController {

    private static final MediaType XLSX = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final ReceptionQuery receptions;

    public ReceptionController(ReceptionQuery receptions) {
        this.receptions = receptions;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('PERM_STOCK_VIEW')")
    public ReceptionQuery.Page list(Authentication auth, @RequestParam(required = false) String q, @RequestParam(required = false) String status,
                                    @RequestParam(required = false) UUID projectId, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                    @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                    @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return receptions.list(auth, new ReceptionQuery.Filter(q, status, projectId, from, to), page, size);
    }

    @GetMapping("/export")
    @PreAuthorize("hasAuthority('PERM_STOCK_VIEW')")
    public ResponseEntity<byte[]> export(Authentication auth, @RequestParam(required = false) String q, @RequestParam(required = false) String status,
                                         @RequestParam(required = false) UUID projectId, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to) {
        return ResponseEntity.ok().contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("receptions.xlsx").build().toString())
                .body(receptions.export(auth, new ReceptionQuery.Filter(q, status, projectId, from, to)));
    }

    @GetMapping("/expected")
    @PreAuthorize("hasAuthority('PERM_STOCK_MOVE')")
    public ReceptionQuery.Waiting expected(Authentication auth) {
        return receptions.expected(auth);
    }

    @GetMapping("/orders")
    @PreAuthorize("hasAuthority('PERM_STOCK_MOVE')")
    public List<ReceptionQuery.ToReceive> orders(Authentication auth, @RequestParam UUID projectId) {
        return receptions.toReceive(auth, projectId);
    }

    @GetMapping("/left")
    @PreAuthorize("hasAuthority('PERM_STOCK_MOVE')")
    public List<ReceptionQuery.Left> left(Authentication auth, @RequestParam UUID orderId) {
        return receptions.left(auth, orderId);
    }
}
