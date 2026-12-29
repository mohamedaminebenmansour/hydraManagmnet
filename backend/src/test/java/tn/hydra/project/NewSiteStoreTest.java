package tn.hydra.project;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

/** T341: a new chantier has its store from the first day, so material can be sent there before any delivery. Invented data only. */
class NewSiteStoreTest extends WebCompany {

    @Test
    void newChantier_hasOneStore_andReceivesATransfer() {
        String site = JsonPath.read(ok(post(gerant, "/api/projects", "{\"name\":\"PRJ-NEUF\"}")), "$.id");
        List<UUID> stores = jdbc.queryForList("select id from stock_location where org_id = ? and project_id = ?::uuid and type = 'SITE' and active", UUID.class, org, site);
        assertThat(stores).hasSize(1);
        assertThat(ok(get(gerant, "/api/stock/locations"))).contains("Dépôt PRJ-NEUF");

        UUID central = id("insert into stock_location (org_id, type, name, created_by) values (?, 'CENTRAL', 'Magasin', ?) returning id", org, gerantId);
        UUID item = id("insert into stock_item (org_id, code, name, uom, created_by) values (?, 'TUB-1', 'Tube', 'ML', ?) returning id", org, gerantId);
        id("insert into stock_move (org_id, item_id, move_type, to_location_id, qty, uom, move_date, created_by) values (?, ?, 'IN', ?, 50, 'ML', now(), ?) returning id", org, item, central, gerantId);
        ok(post(gerant, "/api/stock/moves", "{\"moveType\":\"TRANSFER\",\"itemId\":\"" + item + "\",\"qty\":20,\"uom\":\"ML\",\"fromLocationId\":\"" + central + "\",\"toLocationId\":\"" + stores.getFirst() + "\"}"));
        assertThat(jdbc.queryForObject("select count(*) from stock_location where project_id = ?::uuid", Integer.class, site)).isEqualTo(1);
    }
}
