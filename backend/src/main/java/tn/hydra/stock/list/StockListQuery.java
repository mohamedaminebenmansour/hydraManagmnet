package tn.hydra.stock.list;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.common.ExcelTable;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** T209: « En stock » and « Mouvements », filtered, paged and exported by the server. A person sees the central store and the stores of the chantiers they see. Never a price. */
@Service
public class StockListQuery {

    /** Same limit as the screens had: at most 10 units left is « Faible ». */
    private static final String LEVEL = "case when b.balance_qty < 0 then 'NEGATIVE' when b.balance_qty <= 10 then 'LOW' else 'OK' end";

    public record StockFilter(UUID projectId, UUID locationId, String level, String q) {}

    public record StockRow(UUID itemId, String item, String code, String unit, UUID locationId, String location, boolean central, String projectName, BigDecimal quantity, String level) {}

    /** articles and places: how many different ones in all the lines found. A sum of quantities would add metres to pieces. */
    public record StockPage(List<StockRow> items, long total, int page, int size, long articles, long places) {}

    public record MoveFilter(UUID projectId, UUID locationId, UUID itemId, String kind, LocalDate from, LocalDate to, String q) {}

    /** cancelled: taken back since by an opposite move. delivery: written by a reception. */
    public record MoveRow(UUID id, LocalDate day, String kind, String item, BigDecimal quantity, String unit, String fromPlace, String toPlace, UUID projectId, String projectName, String author,
                          String note, long papers, boolean delivery, boolean cancelled) {}

    public record MoveList(List<MoveRow> items, long total, int page, int size) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    public StockListQuery(JdbcTemplate jdbc, AppUserRepository users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    /** T222: articles = how many different articles are in this store now. */
    public record PlaceRow(UUID id, String name, String code, boolean central, String projectName, boolean active, long articles) {}

    public record PlacePage(List<PlaceRow> items, long total, int page, int size) {}

    public record PlaceFilter(UUID projectId, String state, String q) {}

    AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(); }

    // ---- What is in the stores ----

    private static final String STOCK = """
             from stock_balance b join stock_item i on i.id = b.item_id join stock_location l on l.id = b.location_id left join project p on p.id = l.project_id
            """;

    public StockPage stock(AppUser me, StockFilter f, int page, int size) {
        int p = Math.max(page, 0), s = Math.clamp(size, 1, 200);
        List<Object> args = new ArrayList<>();
        String where = stockWhere(me, f, args);
        List<StockRow> rows = stockRows(where, " limit " + s + " offset " + (long) p * s, args);
        return jdbc.queryForObject("select count(*), count(distinct b.item_id), count(distinct b.location_id)" + STOCK + where,
                (rs, i) -> new StockPage(rows, rs.getLong(1), p, s, rs.getLong(2), rs.getLong(3)), args.toArray());
    }

    public byte[] stockExcel(AppUser me, StockFilter f) {
        List<Object> args = new ArrayList<>();
        String where = stockWhere(me, f, args);
        List<Object[]> rows = stockRows(where, " limit 20000", args).stream()
                .map(r -> new Object[] {r.item(), r.code(), r.location(), r.projectName(), r.quantity(), r.unit(), switch (r.level()) { case "NEGATIVE" -> "Négatif"; case "LOW" -> "Faible"; default -> "En stock"; }}).toList();
        return ExcelTable.write("Stock", new String[] {"Article", "Code", "Emplacement", "Chantier", "Quantité", "Unité", "État"}, rows);
    }

    private List<StockRow> stockRows(String where, String limit, List<Object> args) {
        return jdbc.query("select b.item_id, i.name, i.code, i.uom, b.location_id, l.name, l.type = 'CENTRAL', p.name, b.balance_qty, " + LEVEL + STOCK + where + " order by i.name, l.name, b.item_id, b.location_id" + limit,
                (rs, n) -> new StockRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getObject(5, UUID.class), rs.getString(6), rs.getBoolean(7), rs.getString(8),
                        rs.getBigDecimal(9), rs.getString(10)), args.toArray());
    }

    private static String stockWhere(AppUser me, StockFilter f, List<Object> args) {
        StringBuilder w = new StringBuilder(" where b.org_id = ? and l.active and i.active and b.balance_qty <> 0");
        args.add(me.getOrgId());
        if (!Boolean.TRUE.equals(me.getIsOwner())) { w.append(" and (l.type = 'CENTRAL' or hydra_sees_project(l.project_id, ?, 'STOCK_VIEW'))"); args.add(me.getId()); }
        if (f.projectId() != null) { w.append(" and l.project_id = ?"); args.add(f.projectId()); }
        if (f.locationId() != null) { w.append(" and b.location_id = ?"); args.add(f.locationId()); }
        if (given(f.level())) { w.append(" and ").append(LEVEL).append(" = ?"); args.add(f.level()); }
        if (given(f.q())) { w.append(" and lower(concat_ws(' ', i.name, i.code, l.name, p.name)) like ?"); args.add(like(f.q())); }
        return w.toString();
    }

    // ---- The stores (T222). What a person holds in hand is another list ----

    private static final String PLACES = " from stock_location l left join project p on p.id = l.project_id";

    public PlacePage places(AppUser me, PlaceFilter f, int page, int size) {
        int p = Math.max(page, 0), s = Math.clamp(size, 1, 200);
        List<Object> args = new ArrayList<>();
        String where = placeWhere(me, f, args);
        return new PlacePage(placeRows(where, " limit " + s + " offset " + (long) p * s, args), jdbc.queryForObject("select count(*)" + PLACES + where, Long.class, args.toArray()), p, s);
    }

    public byte[] placesExcel(AppUser me, PlaceFilter f) {
        List<Object> args = new ArrayList<>();
        String where = placeWhere(me, f, args);
        return ExcelTable.write("Emplacements", new String[] {"Nom", "Type", "Code", "Chantier", "Articles en stock", "État"}, placeRows(where, " limit 20000", args).stream()
                .map(r -> new Object[] {r.name(), r.central() ? "Dépôt central" : "Chantier", r.code(), r.projectName(), BigDecimal.valueOf(r.articles()), r.active() ? "Actif" : "Inactif"}).toList());
    }

    private List<PlaceRow> placeRows(String where, String limit, List<Object> args) {
        return jdbc.query("select l.id, l.name, l.code, l.type = 'CENTRAL', p.name, l.active, (select count(*) from stock_balance b where b.location_id = l.id and b.balance_qty <> 0)"
                + PLACES + where + " order by l.type <> 'CENTRAL', l.name, l.id" + limit,
                (rs, i) -> new PlaceRow(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBoolean(4), rs.getString(5), rs.getBoolean(6), rs.getLong(7)), args.toArray());
    }

    private static String placeWhere(AppUser me, PlaceFilter f, List<Object> args) {
        StringBuilder w = new StringBuilder(" where l.org_id = ? and l.type <> 'HOLDER'");
        args.add(me.getOrgId());
        if (!Boolean.TRUE.equals(me.getIsOwner())) { w.append(" and (l.type = 'CENTRAL' or hydra_sees_project(l.project_id, ?, 'STOCK_VIEW'))"); args.add(me.getId()); }
        if (f.projectId() != null) { w.append(" and l.project_id = ?"); args.add(f.projectId()); }
        if ("ACTIVE".equals(f.state())) w.append(" and l.active");
        if ("INACTIVE".equals(f.state())) w.append(" and not l.active");
        if (given(f.q())) { w.append(" and lower(concat_ws(' ', l.name, l.code, p.name)) like ?"); args.add(like(f.q())); }
        return w.toString();
    }

    // ---- What moved ----

    private static final String CANCELLED = "exists (select 1 from stock_move r where r.reverses_id = m.id)";
    private static final String MOVES = """
             from stock_move m join stock_item i on i.id = m.item_id left join stock_location fl on fl.id = m.from_location_id left join stock_location tl on tl.id = m.to_location_id
             left join project p on p.id = m.project_id left join app_user u on u.id = m.created_by
            """;

    public MoveList moves(AppUser me, MoveFilter f, int page, int size) {
        int p = Math.max(page, 0), s = Math.clamp(size, 1, 200);
        List<Object> args = new ArrayList<>();
        String where = moveWhere(me, f, args);
        return new MoveList(moveRows(where, " limit " + s + " offset " + (long) p * s, args), jdbc.queryForObject("select count(*)" + MOVES + where, Long.class, args.toArray()), p, s);
    }

    public byte[] movesExcel(AppUser me, MoveFilter f) {
        List<Object> args = new ArrayList<>();
        String where = moveWhere(me, f, args);
        List<Object[]> rows = moveRows(where, " limit 20000", args).stream().map(r -> new Object[] {r.day(), word(r.kind()), r.item(), r.quantity(), r.unit(), r.fromPlace(), r.toPlace(), r.projectName(),
                r.delivery() ? "Réception" : "", r.cancelled() ? "Annulé" : "", r.papers(), r.author(), r.note()}).toList();
        return ExcelTable.write("Mouvements", new String[] {"Jour", "Type", "Article", "Quantité", "Unité", "De", "Vers", "Chantier", "Origine", "État", "Papiers", "Écrit par", "Note"}, rows);
    }

    private static String word(String kind) {
        return switch (kind) { case "IN" -> "Entrée"; case "OUT" -> "Sortie"; case "TRANSFER" -> "Transfert"; case "ADJUST" -> "Ajustement"; case "DIRECT_USE" -> "Utilisation directe"; default -> kind; };
    }

    private List<MoveRow> moveRows(String where, String limit, List<Object> args) {
        return jdbc.query("select m.id, m.move_date, m.move_type::text, i.name, m.qty, m.uom, fl.name, tl.name, m.project_id, p.name, u.full_name, m.note,"
                + " (select count(*) from (select d.document_id from stock_move_document d where d.move_id = m.id union select m.document_id where m.document_id is not null) x), m.bl_line_id is not null, "
                + CANCELLED + MOVES + where + " order by m.move_date desc, m.created_at desc, m.id" + limit,
                (rs, n) -> new MoveRow(rs.getObject(1, UUID.class), rs.getDate(2) == null ? null : rs.getDate(2).toLocalDate(), rs.getString(3), rs.getString(4), rs.getBigDecimal(5), rs.getString(6),
                        rs.getString(7), rs.getString(8), rs.getObject(9, UUID.class), rs.getString(10), rs.getString(11), rs.getString(12), rs.getLong(13), rs.getBoolean(14), rs.getBoolean(15)),
                args.toArray());
    }

    private static String moveWhere(AppUser me, MoveFilter f, List<Object> args) {
        StringBuilder w = new StringBuilder(" where m.org_id = ?");
        args.add(me.getOrgId());
        if (!Boolean.TRUE.equals(me.getIsOwner())) {
            w.append(" and (coalesce(fl.type, tl.type) = 'CENTRAL' or hydra_sees_project(m.project_id, ?, 'STOCK_VIEW'))");
            args.add(me.getId());
        }
        if (f.projectId() != null) { w.append(" and m.project_id = ?"); args.add(f.projectId()); }
        if (f.locationId() != null) { w.append(" and ? in (m.from_location_id, m.to_location_id)"); args.add(f.locationId()); }
        if (f.itemId() != null) { w.append(" and m.item_id = ?"); args.add(f.itemId()); }
        if (given(f.kind())) { w.append(" and m.move_type::text = ?"); args.add(f.kind()); }
        if (f.from() != null) { w.append(" and m.move_date >= ?"); args.add(Date.valueOf(f.from())); }
        if (f.to() != null) { w.append(" and m.move_date <= ?"); args.add(Date.valueOf(f.to())); }
        if (given(f.q())) { w.append(" and lower(concat_ws(' ', i.name, i.code, fl.name, tl.name, p.name, u.full_name, m.note)) like ?"); args.add(like(f.q())); }
        return w.toString();
    }

    private static boolean given(String s) { return s != null && !s.isBlank(); }

    private static String like(String q) { return "%" + q.trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%"; }
}
