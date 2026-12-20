package tn.hydra.cash.voucher;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDate;
import java.util.UUID;

/**
 * V1.9 (D150): the « bon pour paiement » and the payment modes of the company.
 *   GET      /api/cash/vouchers(/export)               list of the bons
 *   GET      /api/cash/vouchers/{movementId}(/pdf)     one bon; POST …/proof attaches the signed paper
 *   GET/PUT  /api/cash/payment-settings                modes, fields, look of the bon; GET …/sample: an example
 */
@RestController
@RequestMapping("/api/cash")
public class VoucherController {

    private final VoucherService vouchers;
    private final VoucherFiling filing;
    private final VoucherQuery query;
    private final PaymentModes modes;

    public VoucherController(VoucherService vouchers, VoucherFiling filing, VoucherQuery query, PaymentModes modes) {
        this.vouchers = vouchers;
        this.filing = filing;
        this.query = query;
        this.modes = modes;
    }

    @GetMapping("/vouchers")
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    public VoucherQuery.Page list(
            @RequestParam(required = false) String tab, @RequestParam(required = false) UUID projectId,
            @RequestParam(required = false) UUID partyId, @RequestParam(required = false) String state,
            @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return query.list(vouchers.me(auth), new VoucherQuery.Filter(tab, projectId, partyId, state, from, to, q), page, size);
    }

    @GetMapping("/vouchers/export")
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    public ResponseEntity<byte[]> export(
            @RequestParam(required = false) String tab, @RequestParam(required = false) UUID projectId,
            @RequestParam(required = false) UUID partyId, @RequestParam(required = false) String state,
            @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) String q, Authentication auth) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"bons-pour-paiement.xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(query.export(vouchers.me(auth), new VoucherQuery.Filter(tab, projectId, partyId, state, from, to, q)));
    }

    @GetMapping("/vouchers/{movementId}")
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    public VoucherService.Card card(@PathVariable UUID movementId, Authentication auth) {
        return vouchers.card(auth, movementId);
    }

    @GetMapping("/vouchers/{movementId}/pdf")
    @PreAuthorize("hasAuthority('PERM_CASH_READ')")
    public ResponseEntity<byte[]> pdf(@PathVariable UUID movementId, Authentication auth) {
        return pdf(filing.open(auth, movementId), "bon-pour-paiement.pdf");
    }

    @PostMapping(value = "/vouchers/{movementId}/proof", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize("hasAuthority('PERM_CASH_DRAFT')")
    public VoucherService.Card proof(@PathVariable UUID movementId, @RequestParam("file") MultipartFile file, Authentication auth) {
        return vouchers.attachProof(auth, movementId, file);
    }

    @GetMapping("/payment-settings")
    @PreAuthorize("hasAnyAuthority('PERM_CASH_READ', 'PERM_ORG_SETTINGS')")
    public PaymentModes.Settings settings(Authentication auth) {
        return modes.settings(vouchers.me(auth));
    }

    @PutMapping("/payment-settings")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    public PaymentModes.Settings save(@RequestBody PaymentModes.Settings req, Authentication auth) {
        return modes.save(vouchers.me(auth), req);
    }

    @GetMapping("/payment-settings/sample")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    public ResponseEntity<byte[]> sample(Authentication auth) {
        return pdf(vouchers.sample(auth), "exemple-de-bon.pdf");
    }

    private static ResponseEntity<byte[]> pdf(byte[] file, String name) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "inline; filename=\"" + name + "\"")
                .contentType(MediaType.APPLICATION_PDF).cacheControl(CacheControl.noStore()).body(file);
    }
}
