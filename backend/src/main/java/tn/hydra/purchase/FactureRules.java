package tn.hydra.purchase;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.purchase.domain.Facture;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * V1.3 (D143, docs/modules/tresorerie.md T12): what an invoice must respect before it can be paid. The same supplier
 * invoice is refused twice; a validated invoice has a supplier, a number and an amount; an invoice with a payment is
 * not cancelled.
 */
@Component
public class FactureRules {

    private static final DateTimeFormatter FR = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final JdbcTemplate jdbc;

    public FactureRules(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /**
     * Same supplier, same number (case, spaces and punctuation ignored), same year: refused. A cancelled invoice does
     * not count. Two people entering it at the same moment wait for each other on the advisory lock.
     */
    public void refuseDuplicate(UUID orgId, UUID factureId, UUID supplierId, String reference, LocalDate date) {
        if (supplierId == null || reference == null || date == null) return;
        String key = jdbc.queryForObject("select hydra_invoice_key(?)", String.class, reference);
        if (key == null || key.isEmpty()) return;
        jdbc.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 0))::text",
                "facture|" + orgId + "|" + supplierId + "|" + key);
        List<Map<String, Object>> same = jdbc.queryForList("""
                select id, reference, invoice_date from facture
                 where org_id = ? and supplier_party_id = ? and hydra_invoice_key(reference) = ?
                   and status <> 'CANCELLED' and id is distinct from ?::uuid
                   and extract(year from invoice_date) = ?
                 order by created_at limit 1
                """, orgId, supplierId, key, factureId, date.getYear());
        if (same.isEmpty()) return;
        Map<String, Object> f = same.get(0);
        throw new BusinessRuleException("FACTURE_DUPLICATE", "Cette facture existe déjà : n° " + f.get("reference")
                + " du " + ((Date) f.get("invoice_date")).toLocalDate().format(FR) + " pour le même fournisseur.",
                (UUID) f.get("id"));
    }

    public void checkComplete(Facture f) {
        if (f.getSupplierPartyId() == null) {
            throw new BusinessRuleException("FACTURE_SUPPLIER_REQUIRED",
                    "Choisissez le fournisseur avant de valider la facture.");
        }
        String key = jdbc.queryForObject("select hydra_invoice_key(?)", String.class, f.getReference());
        if (key == null || key.isEmpty()) {
            throw new BusinessRuleException("FACTURE_NUMBER_REQUIRED",
                    "Saisissez le numéro de la facture du fournisseur avant de la valider.");
        }
        if (f.getAmountTtc() == null || f.getAmountTtc().signum() <= 0) {
            throw new BusinessRuleException("FACTURE_AMOUNT_REQUIRED",
                    "Saisissez le montant TTC avant de valider la facture.");
        }
        BigDecimal withheld = f.getWithheldAmount() == null ? BigDecimal.ZERO : f.getWithheldAmount();
        if (withheld.compareTo(f.getAmountTtc()) >= 0) {
            throw new BusinessRuleException("FACTURE_WITHHELD_TOO_HIGH",
                    "La retenue doit être inférieure au montant TTC.");
        }
    }

    /** Locks the invoice, so a payment being prepared at the same moment waits. */
    public void refuseCancelIfPaid(UUID orgId, UUID factureId) {
        jdbc.queryForList("select id from facture where id = ? and org_id = ? for no key update", factureId, orgId);
        Boolean used = jdbc.queryForObject("""
                select exists (select 1 from payment_allocation_state
                                where facture_id = ? and org_id = ? and state <> 'NONE')
                """, Boolean.class, factureId, orgId);
        if (Boolean.TRUE.equals(used)) {
            throw new BusinessRuleException("FACTURE_HAS_PAYMENT",
                    "Cette facture a un paiement validé ou en cours : contre-passez-le d'abord.");
        }
    }
}
