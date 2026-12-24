package tn.hydra.purchase.match;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.guard.ControlGate;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** T23: an invoice against its delivery and its order, and the list « Rapprochement ». */
@RestController
public class MatchController {

    private final MatchAccess access;
    private final InvoiceMatch match;
    private final LineStateQuery lines;
    private final MatchRule rules;
    private final InvoiceMonth month;

    public MatchController(MatchAccess access, InvoiceMatch match, LineStateQuery lines, MatchRule rules, InvoiceMonth month) {
        this.month = month;
        this.access = access;
        this.match = match;
        this.lines = lines;
        this.rules = rules;
    }

    /** What agrees, what does not, and what the validation will ask. */
    @GetMapping("/api/factures/{id}/match")
    @PreAuthorize("hasAuthority('PERM_INVOICE_READ')")
    public InvoiceMatch.Match match(@PathVariable UUID id, Authentication auth) {
        AppUser me = me(auth);
        access.requireSeen(MatchAccess.Doc.INVOICE, id, me, "INVOICE_READ");
        return match.of(auth, me, id);
    }

    /** T124: is the date of this invoice in a closed month? Asked while it is typed: a draft keeps its date. */
    @GetMapping("/api/factures/month-check")
    @PreAuthorize("hasAuthority('PERM_INVOICE_WRITE')")
    public List<ControlGate.Point> monthCheck(@RequestParam UUID projectId, @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                              @RequestParam(required = false) BigDecimal ttc, Authentication auth) {
        AppUser me = me(auth);
        access.requireSeen(MatchAccess.Doc.PROJECT, projectId, me, "INVOICE_WRITE");
        return month.typed(me, projectId, date, ttc);
    }

    /** The lines of an order, to fill the invoice with what was received and is not invoiced yet. */
    @GetMapping("/api/factures/to-invoice")
    @PreAuthorize("hasAuthority('PERM_INVOICE_WRITE')")
    public List<LineStateQuery.LineState> toInvoice(@RequestParam UUID bcId, Authentication auth) {
        AppUser me = me(auth);
        access.requireSeen(MatchAccess.Doc.ORDER, bcId, me, "INVOICE_WRITE");
        return lines.ofOrder(me.getOrgId(), bcId);
    }

    @GetMapping("/api/factures/match-rule")
    @PreAuthorize("hasAuthority('PERM_INVOICE_READ')")
    public MatchRule.Rule rule(Authentication auth) {
        return rules.of(me(auth).getOrgId());
    }

    @PutMapping("/api/factures/match-rule")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    public MatchRule.Rule changeRule(@RequestBody MatchRule.Rule body, Authentication auth) {
        return rules.change(me(auth).getOrgId(), body);
    }

    @GetMapping("/api/purchase-orders/match")
    @PreAuthorize("hasAuthority('PERM_PURCHASE_READ')")
    public LineStateQuery.Page list(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) UUID supplierId,
                                    @RequestParam(required = false) String status, @RequestParam(required = false) String q,
                                    @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return lines.page(me(auth), new LineStateQuery.Filter(projectId, supplierId, status, q), page, size);
    }

    @GetMapping("/api/purchase-orders/match/export")
    @PreAuthorize("hasAuthority('PERM_PURCHASE_READ')")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) UUID supplierId,
                                         @RequestParam(required = false) String status, @RequestParam(required = false) String q, Authentication auth) {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("rapprochement.xlsx").build().toString())
                .body(lines.export(me(auth), new LineStateQuery.Filter(projectId, supplierId, status, q)));
    }

    private AppUser me(Authentication auth) {
        return access.me(auth);
    }
}
