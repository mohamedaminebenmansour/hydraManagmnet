package tn.hydra.stock.catalogue;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.user.AppUser;

import java.util.UUID;

/** CA3: our codes. Always called with the catalogue locked (Families.lock). A number given, and a code replaced, never go to another article. */
@Component
class ItemCodes {

    private final JdbcTemplate jdbc;

    ItemCodes(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    String next(UUID org, Family f, String size) {
        String stem = ItemIdentity.stem(f, size);
        while (true) {
            int n = jdbc.queryForObject("""
                    insert into item_code_counter (org_id, prefix, size, last_no) values (?, ?, ?, 1)
                    on conflict (org_id, prefix, size) do update set last_no = item_code_counter.last_no + 1 returning last_no
                    """, Integer.class, org, f.prefix(), size == null ? "" : size);
            String code = stem + "-" + String.format("%02d", n);
            if (owner(org, code, null) == null) return code;
        }
    }

    void requireFree(UUID org, String code, UUID mine) {
        String name = owner(org, code, mine);
        if (name != null) throw new BusinessRuleException("ITEM_CODE_EXISTS", "Le code « " + code + " » est ou a été celui de « " + name + " » : choisissez-en un autre.");
    }

    /** The code that leaves still finds the article. */
    void retire(AppUser me, UUID item, String code) {
        if (code == null || code.isBlank()) return;
        jdbc.update("insert into item_old_code (org_id, item_id, code, created_by) values (?, ?, ?, ?) on conflict do nothing", me.getOrgId(), item, code, me.getId());
    }

    /** The article that has, or had, this code; null when nobody. */
    private String owner(UUID org, String code, UUID except) {
        return jdbc.queryForList("""
                select i.name from stock_item i where i.org_id = ? and lower(i.code) = lower(?) and i.id is distinct from ?
                union all select i.name from item_old_code o join stock_item i on i.id = o.item_id where o.org_id = ? and lower(o.code) = lower(?) and o.item_id is distinct from ?
                """, String.class, org, code, except, org, code, except).stream().findFirst().orElse(null);
    }
}
