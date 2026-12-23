package tn.hydra.purchase;

import org.springframework.jdbc.core.JdbcTemplate;
import tn.hydra.common.BusinessRuleException;

import java.util.UUID;

/**
 * D222: the same paper is not received twice. Same supplier (the one of the order when the reception names none), same delivery note number (written as for
 * invoices: case, spaces and punctuation ignored) and at least one article in common, within a year. Two receptions of one paper with different articles are
 * two halves of a delivery: allowed. A cancelled reception does not count.
 */
final class DeliveryRules {

    private DeliveryRules() {}

    /** receivedOnly: compare with received papers only (the reception itself), not with the drafts of others. Read in the caller's transaction, lines already written. */
    static void refuseDuplicate(JdbcTemplate jdbc, UUID orgId, UUID id, boolean receivedOnly) {
        String mine = jdbc.query("""
                select coalesce(b.supplier_party_id, o.supplier_party_id)::text || '|' || hydra_invoice_key(b.reference)
                  from bon_livraison b left join purchase_order o on o.id = b.bc_id
                 where b.id = ? and b.org_id = ? and hydra_invoice_key(b.reference) <> ''
                """, (rs, i) -> rs.getString(1), id, orgId).stream().filter(java.util.Objects::nonNull).findFirst().orElse(null);
        if (mine == null) return;
        // Two people with the same paper at the same moment: the second waits, then reads the first.
        jdbc.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 0))::text", "delivery|" + orgId + "|" + mine);
        jdbc.query("""
                select b.id, b.reference, to_char(coalesce(b.received_at, b.created_at) at time zone 'Africa/Tunis', 'DD/MM/YYYY') as day, p.name
                  from bon_livraison b left join purchase_order o on o.id = b.bc_id join project p on p.id = b.project_id
                 where b.org_id = ? and b.id <> ? and b.status::text = any (?) and b.created_at > now() - interval '1 year'
                   and coalesce(b.supplier_party_id, o.supplier_party_id)::text || '|' || hydra_invoice_key(b.reference) = ?
                   and exists (select 1 from bon_livraison_line x join bon_livraison_line y on y.item_id = x.item_id and y.bon_livraison_id = ?
                                where x.bon_livraison_id = b.id)
                 order by b.created_at limit 1
                """, (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
            throw new BusinessRuleException("BL_DUPLICATE", "Le bon de livraison n° " + rs.getString("reference") + " de ce fournisseur est déjà saisi, le "
                    + rs.getString("day") + " sur « " + rs.getString("name") + " », avec le même article. Vérifiez le numéro. Si le premier est faux, annulez-le.",
                    rs.getObject("id", UUID.class));
        }, orgId, id, receivedOnly ? new String[] {"POSTED"} : new String[] {"DRAFT", "POSTED"}, mine, id);
    }
}
