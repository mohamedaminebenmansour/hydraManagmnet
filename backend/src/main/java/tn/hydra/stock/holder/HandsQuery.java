package tn.hydra.stock.holder;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.common.ExcelTable;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.guard.Control;
import tn.hydra.guard.ControlGate.Found;
import tn.hydra.guard.ControlRules;
import tn.hydra.stock.HolderPlaces;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

/**
 * T144 (docs/modules/stock/entre-ses-mains.md): what each subcontractor has in his hands on each chantier. One calculation, the view sub_hands, for the list, his page, his account
 * and the question before a payment. Quantities only, never a price.
 */
@Service
public class HandsQuery {

    /**
     * laid, toExplain: null when nobody wrote how much one unit of the work needs (EM5): then nothing is compared. laidUntil: the last validated situation.
     * tolerance: % of what was given, of the family when it has one (ownTolerance), otherwise of the company (T41 GL2). state: UNKNOWN, LEFT (above the tolerance), SMALL (under it), OVER (more laid than received), OK.
     */
    public record Row(UUID holderId, UUID partyId, String party, UUID projectId, String project, UUID itemId, String item, String unit, BigDecimal received, BigDecimal returned,
                      BigDecimal explained, BigDecimal laid, LocalDate laidUntil, BigDecimal toExplain, String state, BigDecimal tolerance, boolean ownTolerance) {}

    public record Page(List<Row> items, long total, int page, int size) {}

    public record Filter(UUID projectId, UUID partyId, String state, String q) {}

    /** One move of his account. kind: GIVEN, RETURN, OFFCUT, LOSS, OWED, LENT and BORROWED (place = the other subcontractor). cancelled: taken back since. photo: true when a paper is attached. own: typed here, so it is taken back here. */
    public record Act(UUID moveId, LocalDate day, String kind, UUID itemId, String item, BigDecimal quantity, String unit, String place, String reason, String author, Instant typedAt, boolean cancelled,
                      UUID paper, boolean own) {}

    public record Store(UUID id, String name) {}

    /** toConfirm: a delivery that he signed alone and nobody of ours confirmed. canReturn, canExplain: the rights of the person who looks. */
    public record One(UUID id, UUID partyId, String party, UUID projectId, String project, List<Row> rows, List<Act> acts, List<Store> stores, int toConfirm, boolean canReturn, boolean canExplain,
                      boolean canWriteNeed, List<HandsWorks.Detail> details, BigDecimal tolerance, List<HolderPlaces.Holder> others) {}

    /** On his account: the lines that need a look, and how many have no need written. holderId null: he never had anything. */
    public record Summary(UUID holderId, List<Row> open, int unknown, int materials) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final ControlRules rules;
    private final PaperFiles papers;
    private final HandsWorks works;
    private final HolderPlaces holders;

    public HandsQuery(JdbcTemplate jdbc, AppUserRepository users, ControlRules rules, PaperFiles papers, HandsWorks works, HolderPlaces holders) {
        this.holders = holders;
        this.jdbc = jdbc;
        this.users = users;
        this.rules = rules;
        this.papers = papers;
        this.works = works;
    }

    AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(); }

    private static final String STATE = "case when h.to_explain is null then 'UNKNOWN' when h.to_explain > h.received * coalesce(f.tolerance_pct, c.pct) / 100 then 'LEFT' when h.to_explain > 0 then 'SMALL' when h.to_explain < 0 then 'OVER' else 'OK' end";
    private static final String ROWS = "select h.location_id, h.party_id, t.name as party, h.project_id, p.name as project, h.item_id, i.name as item, i.uom, h.received, h.returned, h.explained, h.laid, h.laid_until, h.to_explain, "
            + STATE + " as state, coalesce(f.tolerance_pct, c.pct), f.tolerance_pct is not null from sub_hands h cross join (select ?::numeric as pct) c join party t on t.id = h.party_id join project p on p.id = h.project_id join stock_item i on i.id = h.item_id left join item_family f on f.id = i.family_id";
    private static final String WORST_FIRST = " order by array_position(array['LEFT', 'OVER', 'UNKNOWN', 'SMALL', 'OK'], x.state), x.party, x.project, x.item";
    private static final RowMapper<Row> ROW = (rs, n) -> new Row(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5),
            rs.getObject(6, UUID.class), rs.getString(7), rs.getString(8), rs.getBigDecimal(9), rs.getBigDecimal(10), rs.getBigDecimal(11), rs.getBigDecimal(12), rs.getObject(13, LocalDate.class),
            rs.getBigDecimal(14), rs.getString(15), rs.getBigDecimal(16), rs.getBoolean(17));

    public Page list(Authentication auth, Filter f, int page, int size) {
        AppUser me = me(auth);
        int p = Math.max(page, 0), s = Math.clamp(size, 1, 200);
        List<Object> args = new ArrayList<>();
        String from = found(me, f, args);
        long total = jdbc.queryForObject("select count(*) " + from, Long.class, args.toArray());
        return new Page(jdbc.query("select x.* " + from + WORST_FIRST + " limit " + s + " offset " + (long) p * s, ROW, args.toArray()), total, p, s);
    }

    public byte[] export(Authentication auth, Filter f) {
        List<Object> args = new ArrayList<>();
        String from = found(me(auth), f, args);
        List<Object[]> rows = jdbc.query("select x.* " + from + WORST_FIRST + " limit 20000", ROW, args.toArray()).stream().map(r -> new Object[] {r.party(), r.project(), r.item(), r.unit(), r.received(),
                r.returned(), r.explained(), r.laid(), r.laidUntil(), r.toExplain(), r.tolerance(), word(r.state())}).toList();
        return ExcelTable.write("Chez qui", new String[] {"Sous-traitant", "Chantier", "Matériel", "Unité", "Reçu", "Rendu", "Expliqué", "Posé", "Posé jusqu'au", "À expliquer", "Toléré (%)", "État"}, rows);
    }

    private String found(AppUser me, Filter f, List<Object> args) {
        StringBuilder w = new StringBuilder("from (").append(ROWS).append(" where h.org_id = ? and hydra_sees_project(h.project_id, ?, 'STOCK_VIEW')) x where true");
        args.addAll(List.of(tolerance(me.getOrgId()), me.getOrgId(), me.getId()));
        if (f.projectId() != null) { w.append(" and x.project_id = ?"); args.add(f.projectId()); }
        if (f.partyId() != null) { w.append(" and x.party_id = ?"); args.add(f.partyId()); }
        if (f.state() != null && !f.state().isBlank()) { w.append(" and x.state = ?"); args.add(f.state()); }
        if (f.q() != null && !f.q().isBlank()) {
            w.append(" and lower(concat_ws(' ', x.party, x.project, x.item)) like ?");
            args.add("%" + f.q().trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        return w.toString();
    }

    public One one(Authentication auth, UUID holderId) {
        AppUser me = me(auth);
        Head h = head(me, holderId, "STOCK_VIEW");
        // Every account of the chantier: the difference of one may be in the hands of another (T41 GL4).
        List<Row> all = jdbc.query(ROWS + " where h.org_id = ? and h.project_id = ? order by i.name", ROW, tolerance(me.getOrgId()), me.getOrgId(), h.project());
        List<Row> rows = all.stream().filter(r -> r.holderId().equals(holderId)).toList();
        List<Act> acts = jdbc.query("""
                select m.id, m.move_date, coalesce(a.kind, case when m.to_location_id = ? then 'GIVEN' when m.move_type = 'TRANSFER' then 'RETURN' else 'LOSS' end), i.id, i.name, m.qty, m.uom,
                       case when a.twin_move_id is not null then (select o.name from holder_act x join stock_location q on q.id = x.location_id join party o on o.id = q.party_id where x.move_id = a.twin_move_id)
                            when m.to_location_id = ? then coalesce(f.name, 'Livré directement') else t.name end, coalesce(a.reason, case when a.id is null then m.note end),
                       coalesce(u.full_name, u.email), m.created_at, exists (select 1 from stock_move r where r.reverses_id = m.id), coalesce(a.document_id, b.document_id), a.id is not null
                  from stock_move m join stock_item i on i.id = m.item_id join app_user u on u.id = m.created_by
                  left join stock_location f on f.id = m.from_location_id left join stock_location t on t.id = m.to_location_id
                  left join holder_act a on a.move_id = m.id left join bon_livraison_line l on l.id = m.bl_line_id left join bon_livraison b on b.id = l.bon_livraison_id
                 where m.org_id = ? and ? in (m.from_location_id, m.to_location_id) and m.reverses_id is null order by m.move_date desc, m.created_at desc limit 500
                """, (rs, n) -> new Act(rs.getObject(1, UUID.class), rs.getObject(2, LocalDate.class), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5), rs.getBigDecimal(6), rs.getString(7),
                rs.getString(8), rs.getString(9), rs.getString(10), rs.getTimestamp(11).toInstant(), rs.getBoolean(12), rs.getObject(13, UUID.class), rs.getBoolean(14)),
                holderId, holderId, me.getOrgId(), holderId);
        boolean gives = can(auth, "PERM_STOCK_MOVE") && sees(me, h.project(), "STOCK_MOVE");
        List<Store> stores = !gives ? List.of() : jdbc.query("select id, name from stock_location where org_id = ? and active and (type = 'SITE' and project_id = ? or type = 'CENTRAL') order by type = 'CENTRAL', name",
                (rs, n) -> new Store(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId(), h.project());
        int waits = jdbc.queryForObject("""
                select count(*) from bon_livraison b where b.org_id = ? and b.project_id = ? and b.status = 'POSTED' and b.signer = 'SUB' and b.confirmed_at is null and b.signer_party_id = ?
                """, Integer.class, me.getOrgId(), h.project(), h.party());
        return new One(holderId, h.party(), h.partyName(), h.project(), h.projectName(), rows, acts, stores, waits, gives,
                can(auth, "PERM_STOCK_CONFIRM") && sees(me, h.project(), "STOCK_CONFIRM"), can(auth, "PERM_PURCHASE_WRITE") && sees(me, h.project(), "PURCHASE_WRITE"),
                works.of(me.getOrgId(), h.project(), h.party(), rows, all), tolerance(me.getOrgId()),
                gives ? holders.of(me, h.project()).stream().filter(x -> !x.id().equals(h.party())).toList() : List.of());
    }

    public DownloadFile paper(Authentication auth, UUID holderId, UUID documentId) {
        AppUser me = me(auth);
        head(me, holderId, "STOCK_VIEW");
        if (jdbc.queryForList("""
                select 1 from stock_move m left join holder_act a on a.move_id = m.id left join bon_livraison_line l on l.id = m.bl_line_id left join bon_livraison b on b.id = l.bon_livraison_id
                 where m.org_id = ? and ? in (m.from_location_id, m.to_location_id) and ? in (a.document_id, b.document_id) limit 1
                """, me.getOrgId(), holderId, documentId).isEmpty()) throw new ResourceNotFoundException("PHOTO_NOT_FOUND", "Photo introuvable.");
        return papers.open(me.getOrgId(), documentId);
    }

    /** For his account. The caller has checked that this person sees the contract. */
    public Summary of(UUID org, UUID project, UUID party) {
        List<Row> rows = jdbc.query(ROWS + " where h.org_id = ? and h.project_id = ? and h.party_id = ? order by i.name", ROW, tolerance(org), org, project, party);
        return new Summary(rows.isEmpty() ? null : rows.getFirst().holderId(), rows.stream().filter(r -> "LEFT".equals(r.state()) || "OVER".equals(r.state())).toList(),
                (int) rows.stream().filter(r -> "UNKNOWN".equals(r.state())).count(), rows.size());
    }

    /** EM7: said before he is paid, never deducted alone (ST7). Only what can be compared. */
    public Optional<Found> beforePayment(UUID org, UUID project, UUID party, BigDecimal amount) {
        if (project == null) return Optional.empty();
        List<Row> left = of(org, project, party).open().stream().filter(r -> "LEFT".equals(r.state())).toList();
        if (left.isEmpty()) return Optional.empty();
        String first = left.stream().limit(3).map(r -> number(r.toExplain()) + " " + r.unit() + " de « " + r.item() + " »").reduce((a, b) -> a + ", " + b).orElseThrow();
        return Optional.of(new Found(Control.SUB_MATERIAL_LEFT, amount, "Matériel reçu, ni posé ni rendu : " + first + (left.size() > 3 ? " et " + (left.size() - 3) + " autres" : "")
                + ". À compter avec lui avant de payer (« Chez qui ? »)."));
    }

    record Head(UUID id, UUID project, String projectName, UUID party, String partyName) {}

    Head head(AppUser me, UUID holderId, String right) {
        return jdbc.query("""
                select l.id, p.id, p.name, t.id, t.name from stock_location l join project p on p.id = l.project_id join party t on t.id = l.party_id
                 where l.id = ? and l.org_id = ? and l.type = 'HOLDER' and hydra_sees_project(l.project_id, ?, ?)
                """, (rs, n) -> new Head(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5)), holderId, me.getOrgId(), me.getId(), right)
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("HOLDER_NOT_FOUND", "Compte de matériel introuvable."));
    }

    /** What is left to explain for one material; null when it cannot be compared. */
    BigDecimal toExplain(UUID org, UUID holderId, UUID itemId) {
        List<BigDecimal> left = jdbc.queryForList("select to_explain from sub_hands where org_id = ? and location_id = ? and item_id = ?", BigDecimal.class, org, holderId, itemId);
        return left.isEmpty() ? null : left.getFirst();                         // findFirst() refuses an empty value
    }

    private BigDecimal tolerance(UUID org) { return rules.limit(org, Control.SUB_MATERIAL_LEFT); }

    private boolean sees(AppUser me, UUID project, String right) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select hydra_sees_project(?, ?, ?)", Boolean.class, project, me.getId(), right));
    }

    private static boolean can(Authentication auth, String right) { return auth.getAuthorities().stream().anyMatch(a -> right.equals(a.getAuthority())); }

    static String number(BigDecimal q) { return q.setScale(3, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString().replace('.', ','); }

    static String word(String state) {
        return switch (state) {
            case "LEFT" -> "À expliquer";
            case "SMALL" -> "Petit écart";
            case "OVER" -> "Posé plus que reçu";
            case "UNKNOWN" -> "Besoin pas écrit";
            default -> "Juste";
        };
    }
}
