package tn.hydra.purchase.delivery;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.user.AppUser;

/** T143, home page: a delivery to confirm on my chantiers, and what is missing and not asked to the supplier yet; T316: what came above the order, to decide, then to give back. target: the delivery when there is one only. */
@Service
public class DeliveryHome {

    public record Todo(String code, long count, LocalDate oldest, UUID target) {}

    private final JdbcTemplate jdbc;

    public DeliveryHome(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<Todo> todo(AppUser me, boolean confirms, boolean buys, boolean stores) {
        List<Todo> out = new ArrayList<>();
        if (confirms) out.add(count(me, "DELIVERY_CONFIRM", DeliveryTruth.TO_CONFIRM, "STOCK_CONFIRM"));
        if (buys) out.add(count(me, "DELIVERY_GAP", DeliveryTruth.GAP, "PURCHASE_WRITE"));
        if (buys) out.add(count(me, "DELIVERY_SURPLUS", DeliveryTruth.SURPLUS, "PURCHASE_WRITE"));
        if (stores) out.add(count(me, "DELIVERY_BACK", DeliveryTruth.TO_GIVE_BACK, "STOCK_MOVE"));
        return out;
    }

    private Todo count(AppUser me, String code, String which, String right) {
        return jdbc.queryForObject("select count(*), min(bl.delivered_on), case when count(*) = 1 then min(bl.id::text) end from bon_livraison bl where bl.org_id = ? and " + which
                + " and hydra_sees_project(bl.project_id, ?, ?)", (rs, i) -> new Todo(code, rs.getLong(1), rs.getObject(2, LocalDate.class), rs.getString(3) == null ? null : UUID.fromString(rs.getString(3))),
                me.getOrgId(), me.getId(), right);
    }
}
