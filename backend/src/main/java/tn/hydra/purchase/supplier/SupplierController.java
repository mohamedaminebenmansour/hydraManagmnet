package tn.hydra.purchase.supplier;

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
import java.util.UUID;

/** T247 « Nos fournisseurs »: the list and its Excel. */
@RestController
@RequestMapping("/api/purchase-orders/suppliers")
@PreAuthorize("hasAuthority('PERM_PURCHASE_READ')")
public class SupplierController {

    private final SupplierQuery query;

    public SupplierController(SupplierQuery query) { this.query = query; }

    @GetMapping
    public SupplierQuery.Page page(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                   @RequestParam(required = false) UUID projectId, @RequestParam(required = false) String fact, @RequestParam(required = false) String q,
                                   @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return query.page(auth, new SupplierQuery.Filter(from, to, projectId, fact, q), page, size);
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                         @RequestParam(required = false) UUID projectId, @RequestParam(required = false) String fact, @RequestParam(required = false) String q, Authentication auth) {
        return ExcelTable.file("nos-fournisseurs.xlsx", query.excel(auth, new SupplierQuery.Filter(from, to, projectId, fact, q)));
    }
}
