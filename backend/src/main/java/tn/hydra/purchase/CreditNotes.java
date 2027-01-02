package tn.hydra.purchase;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * T451 (docs/modules/purchase/avoirs.md AV1 to AV6): the credit note of a supplier. It names the invoice it lowers, and never takes off more than what is left to pay on it.
 * It is a validated invoice with negative amounts: the chantier costs less, and « À payer », « Tiers » and the payment read the rest of the invoice after it.
 */
@Service
public class CreditNotes {

    /** Amounts as written on the paper, positive. */
    public record Request(String reference, LocalDate date, BigDecimal amountHt, BigDecimal amountTva, String reason) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final FactureRules rules;
    private final EventLogService audit;

    public CreditNotes(JdbcTemplate jdbc, AppUserRepository users, FactureRules rules, EventLogService audit) {
        this.jdbc = jdbc;
        this.users = users;
        this.rules = rules;
        this.audit = audit;
    }

    /** The caller has checked that this person may open the invoice and write one. */
    @Transactional
    public UUID write(Authentication auth, UUID invoice, Request r) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        BigDecimal ht = amount(r.amountHt()), vat = r.amountTva() == null ? BigDecimal.ZERO : r.amountTva().setScale(3, RoundingMode.HALF_UP);
        if (ht.signum() <= 0 || vat.signum() < 0) throw new BadRequestException("CREDIT_AMOUNT", "Écrivez le montant de l'avoir, plus grand que zéro.");
        if (r.reference() == null || r.reference().isBlank()) throw new BadRequestException("CREDIT_NUMBER", "Écrivez le numéro de l'avoir du fournisseur.");
        if (r.reason() == null || r.reason().trim().length() < 3) throw new BadRequestException("CREDIT_REASON", "Écrivez pourquoi le fournisseur a fait cet avoir.");
        LocalDate day = r.date() == null ? LocalDate.now() : r.date();
        if (day.isAfter(LocalDate.now())) throw new BadRequestException("CREDIT_DATE", "La date de l'avoir est dans le futur.");

        List<Map<String, Object>> rows = jdbc.queryForList("select status, sub_contract_id, credit_of, supplier_party_id, reference, invoice_date from facture where id = ? and org_id = ? for no key update", invoice, me.getOrgId());
        if (rows.isEmpty()) throw new ResourceNotFoundException("FACTURE_NOT_FOUND", "Facture introuvable");
        Map<String, Object> f = rows.getFirst();
        if (f.get("credit_of") != null) throw new BusinessRuleException("CREDIT_OF_CREDIT", "C'est déjà un avoir : ouvrez la facture qu'il diminue.");
        if (!"VALIDATED".equals(f.get("status"))) throw new BusinessRuleException("CREDIT_NOT_VALIDATED", "Validez d'abord la facture. Si elle n'est pas juste, corrigez-la avant de la valider.");
        if (f.get("sub_contract_id") != null) throw new BusinessRuleException("CREDIT_SUBCONTRACT", "Le compte d'un sous-traitant se corrige par son attachement ou une retenue, pas par un avoir.");
        if (day.isBefore(((Date) f.get("invoice_date")).toLocalDate())) throw new BadRequestException("CREDIT_DATE", "L'avoir ne peut pas être avant sa facture.");
        BigDecimal total = ht.add(vat);
        BigDecimal left = jdbc.queryForObject("select left_to_pay from facture_balance where facture_id = ?", BigDecimal.class, invoice);
        if (total.compareTo(left) > 0) {
            throw new BusinessRuleException("CREDIT_TOO_HIGH", left.signum() <= 0
                    ? "Cette facture est déjà payée. Demandez le remboursement au fournisseur, puis écrivez-le comme argent reçu de lui."
                    : "L'avoir dépasse ce qui reste à payer sur cette facture : " + tnd(left) + " TND. Le reste est un remboursement : écrivez-le comme argent reçu du fournisseur.");
        }
        rules.refuseDuplicate(me.getOrgId(), null, (UUID) f.get("supplier_party_id"), r.reference().trim(), day);

        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into facture (id, org_id, project_id, supplier_party_id, bc_id, status, reference, invoice_date, amount_ht, amount_tva, amount_ttc, notes, created_by, credit_of)
                select ?, org_id, project_id, supplier_party_id, bc_id, 'DRAFT', ?, ?, ?, ?, ?, ?, ?, id from facture where id = ?
                """, id, r.reference().trim(), Date.valueOf(day), ht.negate(), vat.negate(), total.negate(), r.reason().trim(), me.getId(), invoice);
        jdbc.update("insert into facture_line (org_id, facture_id, description, qty, unit_price, line_ht, created_by) values (?, ?, ?, 1, ?, ?, ?)",
                me.getOrgId(), id, "Avoir sur la facture " + f.get("reference") + " : " + r.reason().trim(), ht.negate(), ht.negate(), me.getId());
        jdbc.update("update facture set status = 'VALIDATED', updated_at = now() where id = ?", id);
        audit.log("STOCK_FACTURE_CREDITED", "facture", id, "{\"invoiceId\":\"" + invoice + "\",\"amountTtc\":" + total + "}");
        return id;
    }

    private static BigDecimal amount(BigDecimal a) { return a == null ? BigDecimal.ZERO : a.setScale(3, RoundingMode.HALF_UP); }

    private static String tnd(BigDecimal v) {
        DecimalFormatSymbols s = new DecimalFormatSymbols(Locale.FRANCE);
        s.setGroupingSeparator('\u00a0');
        return new DecimalFormat("#,##0.000", s).format(v);
    }
}
