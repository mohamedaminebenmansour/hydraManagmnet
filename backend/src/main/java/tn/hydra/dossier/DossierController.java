package tn.hydra.dossier;

import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.dossier.DossierLinks.Kind;
import tn.hydra.exception.BadRequestException;
import tn.hydra.proof.ProofSheet;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.util.UUID;

/**
 * T159 « Le dossier » (docs/modules/cash/dossier.md).
 *   GET /api/dossiers/{KIND}/{id}, /files/{documentId}, /pdf    any person who may open the first record (checked in DossierQuery, else 404)
 *   GET /api/dossiers/{ATTACHMENT|BILL}/{id}/proofs             the entries of the site behind a paper (T285)
 *   GET /api/dossiers/month?month=, /month/export               AUDIT_VIEW, and only the money and the chantiers this person sees
 */
@RestController
@RequestMapping("/api/dossiers")
public class DossierController {

    private static final String AUDIT = "hasAuthority('PERM_AUDIT_VIEW')";

    private final DossierQuery query;
    private final MonthToSee month;

    DossierController(DossierQuery query, MonthToSee month) {
        this.query = query;
        this.month = month;
    }

    @GetMapping("/{kind}/{id}")
    @PreAuthorize("isAuthenticated()")
    public DossierQuery.Page page(@PathVariable Kind kind, @PathVariable UUID id, Authentication auth) { return query.page(auth, kind, id); }

    @GetMapping("/{kind}/{id}/proofs")
    @PreAuthorize("isAuthenticated()")
    public ProofSheet.Sheet proofs(@PathVariable Kind kind, @PathVariable UUID id, Authentication auth) { return query.proofs(auth, kind, id); }

    @GetMapping("/{kind}/{id}/files/{documentId}")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<Resource> file(@PathVariable Kind kind, @PathVariable UUID id, @PathVariable UUID documentId, Authentication auth) {
        DownloadFile f = query.file(auth, kind, id, documentId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(f.contentType())).cacheControl(CacheControl.noStore()).header("Content-Disposition", "inline").body(f.resource());
    }

    @GetMapping("/{kind}/{id}/pdf")
    @PreAuthorize("isAuthenticated()")
    public ResponseEntity<byte[]> pdf(@PathVariable Kind kind, @PathVariable UUID id, Authentication auth) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_PDF).cacheControl(CacheControl.noStore()).header("Content-Disposition", "attachment; filename=\"dossier-de-paiement.pdf\"").body(query.pdf(auth, kind, id));
    }

    @GetMapping("/month")
    @PreAuthorize(AUDIT)
    public MonthToSee.Page month(@RequestParam(required = false) String month, Authentication auth) { return this.month.page(auth, first(month)); }

    @GetMapping("/month/export")
    @PreAuthorize(AUDIT)
    public ResponseEntity<byte[]> export(@RequestParam(required = false) String month, Authentication auth) {
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"a-regarder.xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")).body(this.month.export(auth, first(month)));
    }

    private static LocalDate first(String month) {
        try {
            return (month == null || month.isBlank() ? YearMonth.now(ZoneId.of("Africa/Tunis")) : YearMonth.parse(month)).atDay(1);
        } catch (DateTimeParseException e) {
            throw new BadRequestException("MONTH_INVALID", "Mois invalide : attendu AAAA-MM.");
        }
    }
}
