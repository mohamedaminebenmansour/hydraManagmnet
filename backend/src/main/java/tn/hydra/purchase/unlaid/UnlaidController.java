package tn.hydra.purchase.unlaid;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.common.ExcelTable;

import java.time.LocalDate;

/** T145 « Matériel non posé »: a read, for who sees the stores. The value asks also COST_READ. */
@RestController
@RequestMapping("/api/stock/unlaid")
@PreAuthorize("hasAuthority('PERM_STOCK_VIEW')")
public class UnlaidController {

    private final UnlaidQuery query;

    public UnlaidController(UnlaidQuery query) { this.query = query; }

    @GetMapping
    public UnlaidQuery.Page page(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate on, @RequestParam(required = false) String projectId, @RequestParam(required = false) String state,
                                 @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return query.page(auth, new UnlaidQuery.Filter(on, projectId, state, q), page, size);
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate on, @RequestParam(required = false) String projectId, @RequestParam(required = false) String state,
                                         @RequestParam(required = false) String q, Authentication auth) {
        return ExcelTable.file("materiel-non-pose.xlsx", query.excel(auth, new UnlaidQuery.Filter(on, projectId, state, q)));
    }
}
