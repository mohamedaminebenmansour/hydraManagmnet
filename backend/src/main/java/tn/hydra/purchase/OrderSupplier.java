package tn.hydra.purchase;

import org.springframework.jdbc.core.JdbcTemplate;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;

import java.util.UUID;

/** Who an order may go to: an active party of the company, not blocked (T92, D219). */
final class OrderSupplier {

    private record Found(String name, String blocked) {}

    private OrderSupplier() {}

    static String name(JdbcTemplate jdbc, UUID party, UUID org) {
        Found f = jdbc.query("select name, blocked_reason from party where id = ? and org_id = ? and active", (rs, i) -> new Found(rs.getString(1), rs.getString(2)), party, org)
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("BC_SUPPLIER_NOT_FOUND", "Fournisseur introuvable dans cette organisation"));
        refuse(f);
        return f.name();
    }

    /** Blocked between the draft and its confirmation: the caller's transaction undoes the confirmation. */
    static void check(JdbcTemplate jdbc, UUID party, UUID org) {
        jdbc.query("select name, blocked_reason from party where id = ? and org_id = ?", (rs, i) -> new Found(rs.getString(1), rs.getString(2)), party, org).forEach(OrderSupplier::refuse);
    }

    private static void refuse(Found f) {
        if (f.blocked() != null) {
            throw new BusinessRuleException("SUPPLIER_BLOCKED", "« " + f.name() + " » est bloqué : « " + f.blocked() + " ». Choisissez un autre fournisseur, ou faites-le débloquer dans sa fiche.");
        }
    }
}
