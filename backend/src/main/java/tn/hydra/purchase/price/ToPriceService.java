package tn.hydra.purchase.price;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.purchase.OrderPrices;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.UUID;

/** T37 A8: writes the price of a line delivered without one. Stock, debt and cost do not move; the invoice decides later. */
@Service
public class ToPriceService {

    private static final BigDecimal MAX = new BigDecimal("1000000000");

    private final JdbcTemplate jdbc;
    private final ToPriceQuery query;
    private final EventLogService audit;
    private final OrderPrices orders;

    public ToPriceService(JdbcTemplate jdbc, ToPriceQuery query, EventLogService audit, OrderPrices orders) {
        this.orders = orders;
        this.jdbc = jdbc;
        this.query = query;
        this.audit = audit;
    }

    /** null takes the price away; 0 means free of charge and the line leaves the list. */
    @Transactional
    public void price(Authentication auth, AppUser me, UUID lineId, BigDecimal price) {
        if (price != null && (price.signum() < 0 || price.stripTrailingZeros().scale() > 3 || price.compareTo(MAX) >= 0)) {
            throw new BadRequestException("PRICE_INVALID", "Écrivez un prix positif, avec trois décimales au plus. Écrivez 0 si c'est gratuit.");
        }
        jdbc.queryForList("select id from bon_livraison_line where id = ? and org_id = ? for no key update", lineId, me.getOrgId());
        if (!query.canPrice(me, lineId)) {
            throw new ResourceNotFoundException("NOT_TO_PRICE", "Cette livraison n'attend plus de prix : elle est déjà facturée ou sa commande a un prix.");
        }
        BigDecimal before = jdbc.queryForObject("select unit_price from bon_livraison_line where id = ? and org_id = ?", BigDecimal.class, lineId, me.getOrgId());
        jdbc.update("""
                update bon_livraison_line set unit_price = ?::numeric, priced_by = ?, priced_at = now(), updated_at = now() where id = ? and org_id = ?
                """, price, me.getId(), lineId, me.getOrgId());
        audit.log("PURCHASE_DELIVERY_PRICED", "bon_livraison_line", lineId, "{\"before\":" + number(before) + ",\"after\":" + number(price) + "}");
        if (price != null) orders.priced(auth, me, lineId);          // D354
    }

    private static String number(BigDecimal n) { return n == null ? "null" : n.toPlainString(); }
}
