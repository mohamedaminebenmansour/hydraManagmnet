package tn.hydra.purchase.unlaid;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.purchase.price.KnownPriceQuery;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * T145 « Matériel non posé » (docs/modules/stock/non-pose.md, MV23): on one day, per chantier, what was bought and is not in the ground. In our stores, and in the hands
 * of the subcontractors minus what their validated attachements laid. A move cancelled since is a mistake: it counts on no day.
 */
@Service
public class UnlaidQuery {

    /** seen: the chantiers of the filter. value: HT, null without a price or without the right to the costs. */
    public record Row(UUID projectId, String project, UUID itemId, String item, String code, String unit, BigDecimal inStore, BigDecimal withOthers, BigDecimal quantity, BigDecimal price, BigDecimal value, String state) {}

    /** value: of every line found, only those with a price; noPrice: how many have none. */
    public record Page(List<Row> items, long total, int page, int size, LocalDate on, boolean seesValue, BigDecimal value, long noPrice) {}

    /** site: a chantier, or « CENTRAL » for the store of the company. */
    public record Filter(LocalDate on, String site, String state, String q) {}

    static final String CENTRAL = "CENTRAL";
    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    private static final int LINES = 20000;

    private static final String STATE = "case when z.quantity < 0 then 'NEGATIVE' when ? and c.price is null then 'NO_PRICE' when z.unknown then 'LAID_UNKNOWN' else 'FINE' end";

    private static final String FROM = """
            with price as (
              select distinct on (k.item_id, lower(trim(k.uom))) k.item_id, lower(trim(k.uom)) as uom, k.price from\s""" + KnownPriceQuery.PRICES + """
               where k.org_id = ? and k.day <= ?""" + KnownPriceQuery.SEEN + """
               order by k.item_id, lower(trim(k.uom)), k.day desc, k.created_at desc),
            held as (
              select l.id, l.type, l.project_id, l.party_id, m.item_id,
                     sum(case when m.move_type in ('IN', 'ADJUST') or m.move_type = 'TRANSFER' and m.to_location_id = l.id then m.qty else -m.qty end) as qty
                from stock_location l join stock_move m on m.org_id = l.org_id and l.id in (m.to_location_id, m.from_location_id)
               where l.org_id = ? and coalesce(m.move_date, m.created_at::date) <= ? and m.reverses_id is null and not exists (select 1 from stock_move r where r.reverses_id = m.id)
               group by l.id, l.type, l.project_id, l.party_id, m.item_id),
            z as (
              select h.project_id, h.item_id, coalesce(sum(h.qty) filter (where h.type <> 'HOLDER'), 0) as in_store,
                     coalesce(sum(greatest(h.qty - coalesce(w.laid, 0), 0)) filter (where h.type = 'HOLDER'), 0) as with_others,
                     coalesce(sum(h.qty) filter (where h.type <> 'HOLDER'), 0) + coalesce(sum(greatest(h.qty - coalesce(w.laid, 0), 0)) filter (where h.type = 'HOLDER'), 0) as quantity,
                     bool_or(h.type = 'HOLDER' and h.qty > 0 and w.laid is null) as unknown
                from held h
                left join lateral (
                  select case when count(n.id) > 0 then round(coalesce(sum(al.quantity * n.per_unit) filter (where t.id is not null), 0), 3) end as laid
                    from sub_contract s join sub_contract_line sl on sl.contract_id = s.id
                    join item_need n on n.org_id = s.org_id and n.project_id = s.project_id and n.article_id = sl.article_id and n.item_id = h.item_id
                    left join sub_attachment_line al on al.contract_line_id = sl.id
                    left join sub_attachment t on t.id = al.attachment_id and t.status = 'VALIDATED' and t.archived_at is null and not t.opening and t.period_end <= ?
                   where h.type = 'HOLDER' and s.project_id = h.project_id and s.party_id = h.party_id and s.archived_at is null) w on true
               group by h.project_id, h.item_id)
            """;
    private static final String TABLES = """
             from z join stock_item i on i.id = z.item_id left join project p on p.id = z.project_id left join price c on c.item_id = z.item_id and c.uom = lower(trim(i.uom))
             where z.quantity <> 0
            """;

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    public UnlaidQuery(JdbcTemplate jdbc, AppUserRepository users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    @Transactional(readOnly = true)
    public Page page(Authentication auth, Filter f, int page, int size) {
        AppUser me = me(auth);
        boolean value = seesValue(auth);
        LocalDate on = day(f.on());
        int p = Math.max(page, 0), s = Math.clamp(size, 1, 200);
        List<Object> args = args(me, on), more = new ArrayList<>();
        String where = where(me, f, value, more);
        args.addAll(more);
        return jdbc.queryForObject(FROM + "select count(*), coalesce(sum(round(z.quantity * c.price, 3)) filter (where z.quantity > 0), 0), count(*) filter (where c.price is null and z.quantity > 0)" + TABLES + where,
                (rs, i) -> new Page(rows(me, on, value, where, more, " limit " + s + " offset " + (long) p * s), rs.getLong(1), p, s, on, value, value ? rs.getBigDecimal(2) : null, value ? rs.getLong(3) : 0),
                args.toArray());
    }

    @Transactional(readOnly = true)
    public byte[] excel(Authentication auth, Filter f) {
        AppUser me = me(auth);
        boolean value = seesValue(auth);
        LocalDate on = day(f.on());
        List<Object> more = new ArrayList<>();
        String where = where(me, f, value, more);
        List<Row> rows = rows(me, on, value, where, more, " limit " + LINES);
        List<Object[]> lines = new ArrayList<>(rows.stream().map(r -> line(value, r.project() == null ? "Dépôt central" : r.project(), r.item(), r.code(), r.unit(), r.inStore(), r.withOthers(), r.quantity(),
                word(r.state()), r.price(), r.value())).toList());
        if (value) lines.add(line(true, "Total", null, null, null, null, null, null, null, null, rows.stream().map(Row::value).filter(v -> v != null).reduce(BigDecimal.ZERO, BigDecimal::add)));
        String[] heads = {"Chantier", "Article", "Code", "Unité", "Dans nos dépôts", "Chez les sous-traitants", "Non posé au " + java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy").format(on), "À savoir",
                "Dernier prix d'achat HT", "Valeur HT"};
        return ExcelTable.write("Matériel non posé", value ? heads : Arrays.copyOf(heads, 8), lines);
    }

    private static Object[] line(boolean value, Object... cells) { return value ? cells : Arrays.copyOf(cells, 8); }

    private List<Row> rows(AppUser me, LocalDate on, boolean value, String where, List<Object> more, String limit) {
        List<Object> args = args(me, on);
        args.add(value);
        args.addAll(more);
        return jdbc.query(FROM + "select z.project_id, p.name, z.item_id, i.name, i.code, i.uom, z.in_store, z.with_others, z.quantity, c.price, case when z.quantity > 0 then round(z.quantity * c.price, 3) end, " + STATE
                        + TABLES + where + " order by p.name nulls first, i.name, z.item_id, z.project_id" + limit,
                (rs, i) -> new Row(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5), rs.getString(6), rs.getBigDecimal(7), rs.getBigDecimal(8),
                        rs.getBigDecimal(9), value ? rs.getBigDecimal(10) : null, value ? rs.getBigDecimal(11) : null, rs.getString(12)), args.toArray());
    }

    private static List<Object> args(AppUser me, LocalDate on) {
        return new ArrayList<>(List.of(me.getOrgId(), on, Boolean.TRUE.equals(me.getIsOwner()), me.getId(), me.getOrgId(), on, on));
    }

    private static String where(AppUser me, Filter f, boolean value, List<Object> args) {
        StringBuilder w = new StringBuilder(" and (? or z.project_id is null or hydra_sees_project(z.project_id, ?, 'STOCK_VIEW'))");
        args.add(Boolean.TRUE.equals(me.getIsOwner()));
        args.add(me.getId());
        if (CENTRAL.equals(f.site())) w.append(" and z.project_id is null");
        else if (f.site() != null && !f.site().isBlank()) { w.append(" and z.project_id::text = ?"); args.add(f.site()); }
        if (f.state() != null && !f.state().isBlank()) { w.append(" and ").append(STATE).append(" = ?"); args.add(value); args.add(f.state()); }
        if (f.q() != null && !f.q().isBlank()) { w.append(" and position(? in lower(concat_ws(' ', i.name, i.code, p.name))) > 0"); args.add(f.q().trim().toLowerCase(Locale.ROOT)); }
        return w.toString();
    }

    /** Without a day, today; a day to come is today: nobody knows what will be laid. */
    private static LocalDate day(LocalDate asked) {
        LocalDate today = LocalDate.now(TUNIS);
        return asked == null || asked.isAfter(today) ? today : asked;
    }

    static String word(String state) {
        return switch (state) {
            case "NEGATIVE" -> "Négatif : une entrée manque";
            case "NO_PRICE" -> "Aucun prix d'achat connu";
            case "LAID_UNKNOWN" -> "Pose non suivie : tout est compté";
            default -> "";
        };
    }

    private static boolean seesValue(Authentication auth) { return auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("PERM_COST_READ")); }

    private AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(); }
}
