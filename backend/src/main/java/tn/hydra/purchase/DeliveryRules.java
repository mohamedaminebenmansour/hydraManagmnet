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

    /** Two clicks, or two people, on one reception: the second waits, then reads what the first one wrote. Called before the reception is read. */
    static void hold(JdbcTemplate jdbc, UUID orgId, UUID delivery) {
        jdbc.queryForList("select id from bon_livraison where id = ? and org_id = ? for update", delivery, orgId);
    }

    /** The order waits too: what is left on it is counted once, and it is not cancelled while goods arrive. Always after {@link #hold}. */
    static void holdOrder(JdbcTemplate jdbc, UUID orgId, UUID order) {
        if (order != null) jdbc.queryForList("select id from purchase_order where id = ? and org_id = ? for update", order, orgId);
    }

    /** A line of an order is received only on the reception of this order: another chantier, or no order at all, would close it for others. */
    static void sameOrder(JdbcTemplate jdbc, UUID orgId, UUID orderLine, UUID order) {
        if (order == null || jdbc.queryForList("select 1 from purchase_order_line where id = ? and org_id = ? and purchase_order_id = ?", orderLine, orgId, order).isEmpty()) {
            throw new BusinessRuleException("BL_LINE_BC_MISMATCH", "Cette ligne n'appartient pas au bon de commande de la réception. Choisissez d'abord la bonne commande.");
        }
    }

    /** Goods arrived on this order: the receptions refer to it, so it stays. Locks the order, a reception of the same moment waits. */
    static void refuseIfReceived(JdbcTemplate jdbc, UUID orgId, UUID order, String cannot) {
        holdOrder(jdbc, orgId, order);
        if (!jdbc.queryForList("select 1 from bon_livraison where bc_id = ? and org_id = ? and status <> 'CANCELLED' limit 1", order, orgId).isEmpty()) {
            throw new BusinessRuleException("BC_RECEIVED", "Des marchandises ont déjà été réceptionnées sur ce bon de commande : " + cannot);
        }
    }

    /** D248: the line of the order says the article and the unit. Another article, or kilos for metres, would close the wrong line of the order and give a false stock. */
    static void sameArticle(JdbcTemplate jdbc, UUID orgId, UUID orderLine, UUID item, String unit) {
        jdbc.query("""
                select i.name as ordered, l.uom, l.item_id, (select r.name from stock_item r where r.id = ? and r.org_id = l.org_id) as received
                  from purchase_order_line l join stock_item i on i.id = l.item_id where l.id = ? and l.org_id = ?
                """, (org.springframework.jdbc.core.RowCallbackHandler) rs -> {
            if (!rs.getObject("item_id", UUID.class).equals(item)) {
                throw new BusinessRuleException("BL_OTHER_ARTICLE", "Cette ligne de la commande est « " + rs.getString("ordered") + " », pas « " + rs.getString("received")
                        + " ». Le fournisseur a livré autre chose ? Ajoutez une ligne sans commande.");
            }
            String asked = rs.getString("uom");
            if (unit != null && !asked.trim().equalsIgnoreCase(unit.trim())) {
                throw new BusinessRuleException("BL_OTHER_UNIT", "« " + rs.getString("ordered") + " » est commandé en " + asked + " : indiquez la quantité reçue en " + asked + ", pas en " + unit + ".");
            }
        }, item, orderLine, orgId);
    }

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
