package tn.hydra.stock;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** T444 (docs/modules/stock/gasoil-du-depot.md GD3 to GD6): the fuel of the day sheets that left our store, waiting for the storekeeper. Litres only, never a price. */
@Service
public class FuelExitQuery {

    /** partyId: the machine of this subcontractor was filled, the litres go to his account as any material. lentTo: our machine worked for him, his account already has these litres. */
    public record Wait(UUID dayId, UUID projectId, String project, LocalDate day, String author, UUID partyId, String party, BigDecimal litres, String machines, String lentTo) {}

    /** projectId null: the central store. */
    public record Store(UUID locationId, String location, UUID itemId, String item, BigDecimal inStock) {}

    /** An exit of fuel already written by hand for this chantier and this day. */
    public record Already(UUID moveId, String item, BigDecimal litres, String location, String receiver, String author) {}

    public record Start(Wait ask, List<Store> stores, List<Already> already) {}

    public record Todo(long count, LocalDate oldest) {}

    static final String FUEL = "lower(trim(i.uom)) in ('l', 'litre', 'litres') and exists (select 1 from item_family f where f.id = i.family_id and f.fuel)";
    private static final int MAX = 200;

    private final JdbcTemplate jdbc;

    public FuelExitQuery(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Transactional(readOnly = true)
    public List<Wait> waiting(AppUser me) { return read(me, "", " order by w.day, p.name, w.day_id, w.party_id limit " + MAX); }

    @Transactional(readOnly = true)
    public Todo todo(AppUser me) {
        return jdbc.queryForObject("select count(*), min(w.day) from fuel_to_give w where w.org_id = ? and hydra_sees_project(w.project_id, ?, 'STOCK_MOVE')",
                (rs, n) -> new Todo(rs.getLong(1), rs.getObject(2, LocalDate.class)), me.getOrgId(), me.getId());
    }

    @Transactional(readOnly = true)
    public Start start(AppUser me, UUID dayId, UUID partyId) {
        Wait w = one(me, dayId, partyId);
        return new Start(w, stores(me, w.projectId()), already(me, w));
    }

    Wait one(AppUser me, UUID dayId, UUID partyId) {
        return read(me, " and w.day_id = ? and w.party_id is not distinct from ?", "", dayId, partyId).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("FUEL_EXIT_NOT_FOUND", "Ce gasoil n'attend plus : une autre personne a peut-être déjà répondu."));
    }

    private List<Wait> read(AppUser me, String and, String order, Object... more) {
        List<Object> args = new java.util.ArrayList<>(List.of(me.getOrgId(), me.getId()));
        args.addAll(java.util.Arrays.asList(more));
        return jdbc.query("""
                select w.day_id, w.project_id, p.name, w.day, coalesce(u.full_name, u.email), w.party_id, t.name, w.litres, w.machines, w.lent_to
                  from fuel_to_give w join project p on p.id = w.project_id join app_user u on u.id = w.created_by left join party t on t.id = w.party_id
                 where w.org_id = ? and hydra_sees_project(w.project_id, ?, 'STOCK_MOVE')
                """ + and + order, (rs, n) -> new Wait(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, LocalDate.class), rs.getString(5),
                rs.getObject(6, UUID.class), rs.getString(7), rs.getBigDecimal(8), rs.getString(9), rs.getString(10)), args.toArray());
    }

    /** The stores this person may take from, the one of the chantier and the one used last first. */
    private List<Store> stores(AppUser me, UUID project) {
        return jdbc.query("""
                select l.id, l.name, i.id, i.name, b.qty from stock_location l cross join stock_item i
                  join lateral (select sum(case when m.move_type = 'ADJUST' or m.to_location_id = l.id then m.qty else -m.qty end) as qty from stock_move m
                                 where m.org_id = i.org_id and m.item_id = i.id and (m.from_location_id = l.id or m.to_location_id = l.id)) b on b.qty > 0
                 where l.org_id = ? and i.org_id = l.org_id and l.active and l.type <> 'HOLDER' and (l.type = 'CENTRAL' or l.project_id = ?) and hydra_sees_project(?, ?, 'STOCK_MOVE')
                   and %s
                 order by l.project_id is null, (select max(m.created_at) from stock_move m where m.org_id = l.org_id and m.item_id = i.id and m.from_location_id = l.id) desc nulls last, l.name, i.name
                """.formatted(FUEL), (rs, n) -> new Store(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getBigDecimal(5)),
                me.getOrgId(), project, project, me.getId());
    }

    /** GD5: never twice. What left the store that day for the same person and is not tied to a sheet yet. */
    List<Already> already(AppUser me, Wait w) {
        return jdbc.query("""
                select m.id, i.name, m.qty, l.name, e.receiver, coalesce(u.full_name, u.email)
                  from stock_move m join stock_item i on i.id = m.item_id left join stock_location l on l.id = m.from_location_id left join app_user u on u.id = m.created_by
                  left join stock_exit_line x on x.move_id = m.id left join stock_exit e on e.id = x.exit_id
                 where m.org_id = ? and m.project_id = ? and m.move_date = ? and m.party_id is not distinct from ? and m.move_type in ('OUT', 'DIRECT_USE') and m.reverses_id is null
                   and e.kind is distinct from 'LOSS' and not exists (select 1 from stock_move v where v.reverses_id = m.id)
                   and not exists (select 1 from fuel_exit f where f.stock_move_id = m.id) and %s order by m.created_at, m.id
                """.formatted(FUEL), (rs, n) -> new Already(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), rs.getString(4), rs.getString(5), rs.getString(6)),
                me.getOrgId(), w.projectId(), java.sql.Date.valueOf(w.day()), w.partyId());
    }
}
