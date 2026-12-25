package tn.hydra.stock;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.guard.CompanyLists;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** T117: what the exit form offers, and the list of the exits. Names and quantities only, never a price. */
@Service
public class StockExitQuery {

    /** projectId null: the central store, the person says for which chantier. */
    public record Place(UUID id, String label, UUID projectId) {}

    public record Choice(UUID id, String label) {}

    /** followed: given to a subcontractor, it stays in his name until he lays it or gives it back (T144, EM1). */
    public record Stocked(UUID id, String name, String unit, BigDecimal inStock, boolean followed) {}

    public record Start(List<Stocked> items, List<Choice> articles, List<Choice> teams, List<Choice> causes, List<String> receivers) {}

    public record Places(List<Place> places, List<Choice> projects) {}

    public record Filter(UUID projectId, String kind, UUID articleId, LocalDate from, LocalDate to, String q) {}

    /** One line of an exit. cancelled: taken back since by an opposite move. */
    public record Row(UUID moveId, UUID exitId, LocalDate day, String kind, UUID projectId, String projectName, String location, String item, BigDecimal quantity, String unit,
                      String receiver, String article, String cause, String note, String author, boolean cancelled, List<UUID> photos) {}

    public record ExitPage(List<Row> items, long total, int page, int size, long losses) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final CompanyLists lists;
    private final PaperFiles papers;

    public StockExitQuery(JdbcTemplate jdbc, AppUserRepository users, CompanyLists lists, PaperFiles papers) {
        this.jdbc = jdbc;
        this.users = users;
        this.lists = lists;
        this.papers = papers;
    }

    AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(); }

    // ---- The form ----

    public Places places(AppUser me) {
        List<Choice> sites = jdbc.query("select p.id, p.name from project p where p.org_id = ? and hydra_sees_project(p.id, ?, 'STOCK_MOVE') order by p.name", StockExitQuery::choice, me.getOrgId(), me.getId());
        List<Place> places = jdbc.query("""
                select l.id, l.name, l.project_id from stock_location l where l.org_id = ? and l.active and l.type <> 'HOLDER' and (l.type = 'CENTRAL' or hydra_sees_project(l.project_id, ?, 'STOCK_MOVE'))
                 order by l.type = 'CENTRAL', l.name
                """, (rs, i) -> new Place(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class)), me.getOrgId(), me.getId());
        return new Places(sites.isEmpty() ? List.of() : places, sites);
    }

    /** The chantier of a store, or for the central store the one that is asked. The person must see it. */
    UUID projectOf(AppUser me, UUID locationId, UUID asked) {
        Place place = places(me).places().stream().filter(p -> p.id().equals(locationId)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("LOCATION_NOT_FOUND", "Dépôt introuvable."));
        UUID project = place.projectId() == null ? asked : place.projectId();
        if (project == null) throw new BadRequestException("EXIT_PROJECT_REQUIRED", "Dites pour quel chantier.");
        if (place.projectId() == null && !jdbc.queryForObject("select exists (select 1 from project p where p.id = ? and p.org_id = ? and hydra_sees_project(p.id, ?, 'STOCK_MOVE'))",
                Boolean.class, project, me.getOrgId(), me.getId())) {
            throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
        }
        return project;
    }

    @Transactional
    public Start start(AppUser me, UUID locationId, UUID projectId) {
        UUID project = projectOf(me, locationId, projectId);
        List<Stocked> items = jdbc.query("""
                select i.id, i.name, i.uom, b.qty, coalesce(f.to_count, false) from stock_item i left join item_family f on f.id = i.family_id
                  join lateral (select sum(case when m.move_type = 'ADJUST' or m.to_location_id = ? then m.qty else -m.qty end) as qty from stock_move m
                                 where m.org_id = i.org_id and m.item_id = i.id and (m.from_location_id = ? or m.to_location_id = ?)) b on b.qty > 0
                 where i.org_id = ? order by i.name
                """, (rs, i) -> new Stocked(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getBigDecimal(4), rs.getBoolean(5)), locationId, locationId, locationId, me.getOrgId());
        List<Choice> articles = jdbc.query("""
                select a.id, min(b.article_label) from project_article a join bordereau_article b on b.org_id = a.org_id and b.project_id = a.project_id and b.article_key = a.id::text
                 where a.org_id = ? and a.project_id = ? and not b.stopped group by a.id order by min(b.sort_order)
                """, StockExitQuery::choice, me.getOrgId(), project);
        List<Choice> causes = lists.open(me.getOrgId(), CompanyLists.Kind.LOSS_CAUSE).stream().filter(c -> !c.stopped()).map(c -> new Choice(c.id(), c.label())).toList();
        List<String> receivers = jdbc.queryForList("""
                select min(trim(e.receiver)) from stock_exit e where e.org_id = ? and e.project_id = ? and e.receiver is not null group by lower(trim(e.receiver)) order by max(e.created_at) desc limit 30
                """, String.class, me.getOrgId(), project);
        return new Start(items, articles, teams(me, project), causes, receivers);
    }

    /** The subcontractors with a contract on this chantier. */
    List<Choice> teams(AppUser me, UUID project) {
        return jdbc.query("select distinct t.id, t.name from sub_contract c join party t on t.id = c.party_id where c.org_id = ? and c.project_id = ? and c.archived_at is null order by t.name",
                StockExitQuery::choice, me.getOrgId(), project);
    }

    private static Choice choice(java.sql.ResultSet rs, int i) throws java.sql.SQLException { return new Choice(rs.getObject(1, UUID.class), rs.getString(2)); }

    // ---- The list ----

    private static final String ARTICLE = """
            (select concat_ws(' — ', nullif(trim(b.article_no), ''), b.designation) from bordereau_line b join bordereau_version v on v.id = b.version_id
              where b.org_id = e.org_id and b.article_id = e.article_id order by v.status = 'ACTIVE' desc, v.version_no desc limit 1)""";
    private static final String FROM = """
             from stock_exit_line x join stock_exit e on e.id = x.exit_id join stock_move m on m.id = x.move_id join stock_item i on i.id = m.item_id
             join project p on p.id = e.project_id join stock_location l on l.id = e.location_id join app_user a on a.id = e.created_by
             left join party t on t.id = m.party_id left join company_list_item c on c.id = e.cause_id
            """;
    private static final String CANCELLED = "exists (select 1 from stock_move r where r.reverses_id = m.id)";

    public ExitPage list(AppUser me, Filter f, int page, int size) {
        int p = Math.max(page, 0), s = Math.clamp(size, 1, 200);
        List<Object> args = new ArrayList<>();
        String where = where(me, f, args);
        List<Row> rows = read(where + " limit " + s + " offset " + (long) p * s, args);
        return jdbc.queryForObject("select count(*), count(*) filter (where e.kind = 'LOSS' and not " + CANCELLED + ")" + FROM + where.substring(0, where.indexOf(" order by")),
                (rs, i) -> new ExitPage(rows, rs.getLong(1), p, s, rs.getLong(2)), args.toArray());
    }

    public byte[] export(AppUser me, Filter f) {
        List<Object> args = new ArrayList<>();
        String where = where(me, f, args);
        List<Object[]> rows = read(where + " limit 20000", args).stream().map(r -> new Object[] {r.day(), "LOSS".equals(r.kind()) ? "Perte" : "Pour le travail", r.projectName(), r.location(),
                r.item(), r.quantity(), r.unit(), r.receiver(), r.article(), r.cause(), r.photos().size(), r.cancelled() ? "Annulée" : "", r.author(), r.note()}).toList();
        return ExcelTable.write("Sorties", new String[] {"Jour", "Type", "Chantier", "Dépôt", "Matériel", "Quantité", "Unité", "Pris par", "Article du bordereau", "Cause", "Photos", "État",
                "Écrite par", "Note"}, rows);
    }

    public DownloadFile photo(AppUser me, UUID documentId) {
        if (jdbc.queryForList("select 1 from stock_exit_photo f join stock_exit e on e.id = f.exit_id where f.document_id = ? and e.org_id = ? and hydra_sees_project(e.project_id, ?, 'STOCK_VIEW')",
                documentId, me.getOrgId(), me.getId()).isEmpty()) throw new ResourceNotFoundException("PHOTO_NOT_FOUND", "Photo introuvable.");
        return papers.open(me.getOrgId(), documentId);
    }

    private List<Row> read(String tail, List<Object> args) {
        return jdbc.query("select m.id, e.id, e.exit_date, e.kind, e.project_id, p.name, l.name, i.name, m.qty, m.uom, coalesce(t.name, e.receiver), " + ARTICLE + ", c.label, e.note, a.full_name, "
                + CANCELLED + ", array(select f.document_id from stock_exit_photo f where f.exit_id = e.id)" + FROM + tail, (rs, n) -> new Row(rs.getObject(1, UUID.class),
                rs.getObject(2, UUID.class), rs.getDate(3).toLocalDate(), rs.getString(4), rs.getObject(5, UUID.class), rs.getString(6), rs.getString(7), rs.getString(8), rs.getBigDecimal(9),
                rs.getString(10), rs.getString(11), rs.getString(12), rs.getString(13), rs.getString(14), rs.getString(15), rs.getBoolean(16), List.of((UUID[]) rs.getArray(17).getArray())),
                args.toArray());
    }

    private static String where(AppUser me, Filter f, List<Object> args) {
        StringBuilder w = new StringBuilder(" where e.org_id = ? and hydra_sees_project(e.project_id, ?, 'STOCK_VIEW')");
        args.add(me.getOrgId());
        args.add(me.getId());
        if (f.projectId() != null) { w.append(" and e.project_id = ?"); args.add(f.projectId()); }
        if (f.kind() != null && !f.kind().isBlank()) { w.append(" and e.kind = ?"); args.add(f.kind()); }
        if (f.articleId() != null) { w.append(" and e.article_id = ?"); args.add(f.articleId()); }
        if (f.from() != null) { w.append(" and e.exit_date >= ?"); args.add(Date.valueOf(f.from())); }
        if (f.to() != null) { w.append(" and e.exit_date <= ?"); args.add(Date.valueOf(f.to())); }
        if (StockExitService.blank(f.q()) != null) {
            w.append(" and lower(concat_ws(' ', i.name, i.code, p.name, t.name, e.receiver, c.label, e.note, a.full_name)) like ?");
            args.add("%" + f.q().trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        return w.append(" order by e.exit_date desc, e.created_at desc, i.name, m.id").toString();
    }
}
