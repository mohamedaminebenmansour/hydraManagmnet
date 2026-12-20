package tn.hydra.purchase.match;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.util.List;
import java.util.UUID;

/** T23: an invoice against its delivery and its order, and the list « Rapprochement ». */
@RestController
public class MatchController {

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final InvoiceMatch match;
    private final LineStateQuery lines;
    private final MatchRule rules;

    public MatchController(JdbcTemplate jdbc, AppUserRepository users, InvoiceMatch match, LineStateQuery lines, MatchRule rules) {
        this.jdbc = jdbc;
        this.users = users;
        this.match = match;
        this.lines = lines;
        this.rules = rules;
    }

    /** What agrees, what does not, and what the validation will ask. */
    @GetMapping("/api/factures/{id}/match")
    @PreAuthorize("hasAuthority('PERM_INVOICE_READ')")
    public InvoiceMatch.Match match(@PathVariable UUID id, Authentication auth) {
        AppUser me = me(auth);
        requireSeen("facture", id, me, "INVOICE_READ", "Facture introuvable");
        return match.of(auth, me, id);
    }

    /** The lines of an order, to fill the invoice with what was received and is not invoiced yet. */
    @GetMapping("/api/factures/to-invoice")
    @PreAuthorize("hasAuthority('PERM_INVOICE_WRITE')")
    public List<LineStateQuery.LineState> toInvoice(@RequestParam UUID bcId, Authentication auth) {
        AppUser me = me(auth);
        requireSeen("purchase_order", bcId, me, "INVOICE_WRITE", "Bon de commande introuvable");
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
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
    }

    /** table is a constant of this class, never a value of the request. Not visible = not found. */
    private void requireSeen(String table, UUID id, AppUser me, String permission, String message) {
        Integer n = jdbc.queryForObject("select count(*) from " + table + " d where d.id = ? and d.org_id = ? and (? or hydra_sees_project(d.project_id, ?, ?))",
                Integer.class, id, me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()), me.getId(), permission);
        if (n == null || n == 0) throw new ResourceNotFoundException("NOT_FOUND", message);
    }
}
