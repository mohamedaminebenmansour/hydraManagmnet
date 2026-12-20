package tn.hydra.cash.insight;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * T28 (docs/modules/cash/ou-va-argent.md): « Où va l'argent ». Every route only reads; the rows are limited by hydra_sees_money.
 *   GET /api/cash/insight/summary        the law of the money and the roots of the tree
 *   GET /api/cash/insight/tree           one level of the tree
 *   GET /api/cash/insight/lines, /export the lines of a node, or of the filter
 *   GET /api/cash/insight/path/{id}      « Suivre ce paiement »
 */
@RestController
@RequestMapping("/api/cash/insight")
@PreAuthorize("hasAuthority('PERM_CASH_READ')")
public class InsightController {

    private static final MediaType XLSX = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final FlowQuery flows;
    private final FlowLines lines;
    private final FlowPath paths;

    public InsightController(FlowQuery flows, FlowLines lines, FlowPath paths) {
        this.flows = flows;
        this.lines = lines;
        this.paths = paths;
    }

    @GetMapping("/summary")
    public FlowQuery.Summary summary(FlowFilter f, Authentication auth) {
        return flows.summary(auth, f);
    }

    @GetMapping("/tree")
    public FlowQuery.Branch tree(FlowFilter f, @RequestParam(required = false) String view, @RequestParam String path,
                                 @RequestParam(defaultValue = "0") int offset, Authentication auth) {
        return flows.branch(auth, f, view, path, offset);
    }

    @GetMapping("/lines")
    public FlowLines.Page lines(FlowFilter f, @RequestParam(required = false) String view, @RequestParam(required = false) String path,
                                @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return lines.page(auth, f, view, path, page, size);
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(FlowFilter f, @RequestParam(required = false) String view, @RequestParam(required = false) String path,
                                         Authentication auth) {
        return ResponseEntity.ok().contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("ou-va-argent.xlsx").build().toString())
                .body(lines.export(auth, f, view, path));
    }

    @GetMapping("/path/{id}")
    public FlowPath.Path path(@PathVariable UUID id, Authentication auth) {
        return paths.of(auth, id);
    }
}
