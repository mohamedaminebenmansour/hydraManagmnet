package tn.hydra.field;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.purchase.BonLivraisonService;
import tn.hydra.purchase.FactureService;
import tn.hydra.user.AppUser;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * T148 (docs/modules/field/papiers.md PA1 to PA8): what a photographed paper becomes. A paper of an invoice is an invoice or a refusal,
 * never only « filed ». The invoice is made by its own module, with its own rules; here it receives the photo and the paper receives the link.
 * Runs inside the decision of {@link SiteEntryService}: the invoice, the link and the decision are written together or not at all.
 */
@Component
public class PaperBecomes {

    /** invoice: a new one, copied from the paper. factureId, blId: already typed, this paper is its proof. */
    public record Paper(FactureService.CreateFactureRequest invoice, UUID factureId, UUID blId) {}

    private final JdbcTemplate jdbc;
    private final FactureService invoices;
    private final BonLivraisonService receipts;
    private final EventLogService audit;

    PaperBecomes(JdbcTemplate jdbc, FactureService invoices, BonLivraisonService receipts, EventLogService audit) {
        this.jdbc = jdbc;
        this.invoices = invoices;
        this.receipts = receipts;
        this.audit = audit;
    }

    /** The papers an invoice comes from: who handed them in, and when. Access is the one of the invoice. */
    public record Origin(UUID entryId, String by, Instant at) {}

    public List<Origin> of(Authentication auth, UUID factureId) {
        FactureService.FactureResponse f = invoices.detail(auth, factureId);
        return jdbc.query("""
                select e.id, coalesce(e.reported_by, a.full_name), e.received_at from site_entry e join app_user a on a.id = e.author_id
                 where e.facture_id = ? order by e.received_at, e.id
                """, (rs, i) -> new Origin(rs.getObject(1, UUID.class), rs.getString(2), rs.getTimestamp(3).toInstant()), f.id());
    }

    void file(Authentication auth, AppUser me, SiteEntryService.Row e, Paper p) {
        switch (e.paperKind()) {
            case "INVOICE" -> decide(me, e, "facture_id", invoice(auth, me, e, p));
            case "DELIVERY" -> decide(me, e, "bl_id", delivery(auth, e, p));
            default -> jdbc.update("update site_entry set status = 'ACCEPTED', decided_by = ?, decided_at = now() where id = ?", me.getId(), e.id());
        }
    }

    void change(AppUser me, SiteEntryService.Row e, String kind) {
        if (!"PAPER".equals(e.kind())) throw new BusinessRuleException("ENTRY_NOT_PAPER", "Cette saisie n'est pas un papier.");
        String now = SiteEntryIntake.checked(kind);
        if (now.equals(e.paperKind())) return;
        jdbc.update("update site_entry set paper_kind = ? where id = ?", now, e.id());
        audit.log("SITE_PAPER_CHANGED", "site_entry", e.id(), "{\"from\":\"" + e.paperKind() + "\",\"to\":\"" + now + "\"}");
    }

    private UUID invoice(Authentication auth, AppUser me, SiteEntryService.Row e, Paper p) {
        if (p == null || p.invoice() == null && p.factureId() == null) {
            throw new BadRequestException("PAPER_INVOICE_REQUIRED", "Une facture ne se classe pas seule : créez la facture, ou choisissez celle qui est déjà saisie.");
        }
        UUID id;
        if (p.invoice() != null) {
            if (!e.projectId().equals(p.invoice().projectId())) throw otherSite();
            id = invoices.create(auth, p.invoice()).id();
        } else {
            FactureService.FactureResponse f = invoices.detail(auth, p.factureId());
            if (!e.projectId().equals(f.projectId())) throw otherSite();
            id = f.id();
            // Locked: somebody cancelling it at this moment waits, or is seen here.
            if ("CANCELLED".equals(jdbc.queryForObject("select status from facture where id = ? for no key update", String.class, id))) {
                throw new BusinessRuleException("FACTURE_CANCELLED", "Cette facture est annulée : créez-en une autre avec ce papier.");
            }
        }
        jdbc.update("update facture set document_id = ? where id = ? and org_id = ? and document_id is null", e.documentId(), id, me.getOrgId());
        return id;
    }

    private UUID delivery(Authentication auth, SiteEntryService.Row e, Paper p) {
        if (p == null || p.blId() == null) {
            throw new BadRequestException("PAPER_DELIVERY_REQUIRED", "Un bon de livraison ne se classe pas seul : enregistrez la réception, ou choisissez celle qui est déjà saisie.");
        }
        BonLivraisonService.BlResponse b = receipts.detail(auth, p.blId());
        if (!e.projectId().equals(b.projectId())) throw otherSite();
        if (!"POSTED".equals(jdbc.queryForObject("select status::text from bon_livraison where id = ? for no key update", String.class, b.id()))) {
            throw new ResourceNotFoundException("BL_NOT_FOUND", "Cette réception n'est pas enregistrée, ou elle est annulée.");
        }
        jdbc.update("update bon_livraison set document_id = ? where id = ? and document_id is null", e.documentId(), b.id());
        return b.id();
    }

    private static BusinessRuleException otherSite() {
        return new BusinessRuleException("PAPER_OTHER_SITE", "Ce papier a été déposé sur un autre chantier. Refusez-le en disant le bon chantier.");
    }

    private void decide(AppUser me, SiteEntryService.Row e, String column, UUID result) {
        jdbc.update("update site_entry set status = 'ACCEPTED', decided_by = ?, decided_at = now(), " + column + " = ? where id = ?", me.getId(), result, e.id());
    }
}
