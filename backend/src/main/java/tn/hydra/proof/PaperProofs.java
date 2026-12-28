package tn.hydra.proof;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Component;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * T285 to T287 (docs/modules/proof/README.md): which accepted entries of the site are behind a paper that asks for money. Fixed when the paper is validated.
 * An entry is in one paper of the subcontractor and in one bill of the client (PV2). The quantity typed by a person never changes here (PV1).
 */
@Component
public class PaperProofs {

    /** The two papers that ask for money. The names of the table are constants, never a text of a person. */
    public enum Side {
        SUB("sub_attachment", "attachment_id", "contract_id", "VALIDATED", "validated_at", "l'attachement"),
        CLIENT("mkt_decompte", "decompte_id", "market_id", "ISSUED", "issued_at", "le décompte");

        final String table, column, owner, done, at, word;

        Side(String table, String column, String owner, String done, String at, String word) {
            this.table = table; this.column = column; this.owner = owner; this.done = done; this.at = at; this.word = word;
        }
    }

    /** The contract or the market. */
    public record Owner(Side side, UUID id, UUID projectId) {}

    /** One line that a paper may hold. id: the line of the contract, null for a client. unit: is this unit the one of the line? */
    public record Wanted(UUID id, String key, String label, String unit, Predicate<String> same) {}

    /** back: the quantity of a corrected entry, taken back. late: older than the paper before this one. inPaper: the number of the paper that held it. now: what the entry became, null when it left this line. */
    public record Item(UUID entryId, Wanted line, BigDecimal quantity, LocalDate day, boolean back, boolean late, Integer inPaper, BigDecimal now) {}

    private record Entry(UUID id, String key, BigDecimal quantity, String unit, LocalDate day) {}
    private record Gone(UUID id, String key, UUID line, BigDecimal quantity, LocalDate day, int paper, UUID nowId, String nowKey, UUID nowContract, BigDecimal now) {}

    private static final String DAY = "(w.captured_at at time zone 'Africa/Tunis')::date";
    private static final DateTimeFormatter FR = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final int SAID = 12;

    private final JdbcTemplate jdbc;

    public PaperProofs(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** What the next paper of this owner would hold, until this day. */
    public List<Item> next(AppUser me, Owner o, List<Wanted> lines, LocalDate end) {
        Side s = o.side();
        LocalDate before = jdbc.queryForObject("select max(period_end) from " + s.table + " where org_id = ? and " + s.owner + " = ? and status = ? and archived_at is null", LocalDate.class, me.getOrgId(), o.id(), s.done);
        List<Item> out = new ArrayList<>();
        Set<UUID> instead = new HashSet<>();
        for (Gone g : gone(me, o)) {
            instead.add(g.nowId());
            Wanted line = lines.stream().filter(l -> l.key().equals(g.key()) && java.util.Objects.equals(l.id(), g.line())).findFirst().orElse(new Wanted(g.line(), g.key(), label(me, g.key()), "", u -> true));
            boolean stays = g.key().equals(g.nowKey()) && (s == Side.CLIENT || o.id().equals(g.nowContract()));
            out.add(new Item(g.id(), line, g.quantity().negate(), g.day(), true, false, g.paper(), stays ? g.now() : null));
        }
        for (Entry e : fresh(me, o, end)) {
            lines.stream().filter(l -> l.key().equals(e.key()) && l.same().test(e.unit())).findFirst()
                    .ifPresent(l -> out.add(new Item(e.id(), l, e.quantity(), e.day(), false, !instead.contains(e.id()) && before != null && !e.day().isAfter(before), null, null)));
        }
        return out;
    }

    /** PV1: the list is fixed. Called in the transaction that freezes the paper, just before it. */
    public void fix(AppUser me, Owner o, UUID paper, List<Item> items) {
        jdbc.batchUpdate("insert into paper_proof (org_id, project_id, " + o.side().column + ", contract_line_id, article_key, entry_id, quantity, taken_back) values (?, ?, ?, ?, ?, ?, ?, ?)",
                items.stream().map(i -> new Object[] {me.getOrgId(), o.projectId(), paper, i.line().id(), i.line().key(), i.entryId(), i.quantity(), i.back()}).toList());
    }

    /** PV3: the bill came back into draft: its entries are free for the next one. */
    public void release(AppUser me, UUID decompte) {
        jdbc.update("update paper_proof set released_at = now() where org_id = ? and decompte_id = ? and released_at is null", me.getOrgId(), decompte);
    }

    /** PV4: what changed under the papers already validated, in words, before the next one is written. */
    public static List<String> changes(Side side, List<Item> items) {
        List<String> all = new ArrayList<>();
        for (Item i : items) {
            String what = "« " + i.line().label() + " » : ", unit = i.line().unit() == null || i.line().unit().isBlank() ? "" : " " + i.line().unit();
            if (i.back()) {
                all.add(what + "la saisie du " + FR.format(i.day()) + ", comptée dans " + side.word + " n°" + i.inPaper() + "" + (i.now() != null && i.now().signum() == 0 ? ", est annulée : ses " + qty(i.quantity().negate()) + unit + " ne comptent plus." : ", est corrigée : " + (i.now() == null
                        ? "ses " + qty(i.quantity().negate()) + unit + " ne comptent plus ici." : qty(i.now()) + " au lieu de " + qty(i.quantity().negate()) + unit + ".")));
            } else if (i.late()) {
                all.add(what + qty(i.quantity()) + unit + " du " + FR.format(i.day()) + ", acceptés après le papier précédent.");
            }
        }
        return all.size() <= SAID ? all : java.util.stream.Stream.concat(all.stream().limit(SAID - 1), java.util.stream.Stream.of("Et " + (all.size() - SAID + 1) + " autres changements.")).toList();
    }

    /** Accepted for this owner, in no paper yet, and not already behind a paper that has no list (PV5). */
    private List<Entry> fresh(AppUser me, Owner o, LocalDate end) {
        Side s = o.side();
        String sql = "select w.entry_id, w.article_key, w.done_quantity, w.done_uom, " + DAY + " from site_work_done w join site_entry e on e.id = w.entry_id"
                + " where w.org_id = ? and w.project_id = ? and w.article_key is not null and w.done_quantity is not null and " + DAY + " <= ?"
                + " and not exists (select 1 from " + s.table + " a where a." + s.owner + " = ? and a.status = '" + s.done + "' and a.archived_at is null and a.proofs_at is null and " + DAY + " <= a.period_end and (a.opening or e.decided_at <= a." + s.at + "))"
                + " and not exists (select 1 from paper_proof p where p.entry_id = w.entry_id and p." + s.column + " is not null and not p.taken_back and p.released_at is null)"
                + (s == Side.SUB ? " and w.contract_id = ?" : "") + " order by w.captured_at, w.entry_id";
        RowMapper<Entry> row = (rs, i) -> new Entry(rs.getObject(1, UUID.class), rs.getString(2), rs.getBigDecimal(3), rs.getString(4), rs.getObject(5, LocalDate.class));
        return s == Side.SUB ? jdbc.query(sql, row, me.getOrgId(), o.projectId(), Date.valueOf(end), o.id(), o.id()) : jdbc.query(sql, row, me.getOrgId(), o.projectId(), Date.valueOf(end), o.id());
    }

    /** In an earlier paper of this owner, and corrected since: with what the last correction says. */
    private List<Gone> gone(AppUser me, Owner o) {
        Side s = o.side();
        return jdbc.query("select p.entry_id, p.article_key, p.contract_line_id, p.quantity, (e.captured_at at time zone 'Africa/Tunis')::date, a.number, n.id, n.article_key, n.contract_id, n.done_quantity"
                        + " from paper_proof p join " + s.table + " a on a.id = p." + s.column + " join site_entry e on e.id = p.entry_id"
                        + " cross join lateral (with recursive c as (select x.id, x.article_key, x.contract_id, x.done_quantity, 1 as n from site_entry x where x.corrects_id = p.entry_id and x.status = 'ACCEPTED'"
                        + "   union all select y.id, y.article_key, y.contract_id, y.done_quantity, c.n + 1 from c join site_entry y on y.corrects_id = c.id and y.status = 'ACCEPTED') select * from c order by c.n desc limit 1) n"
                        + " where p.org_id = ? and a." + s.owner + " = ? and p.released_at is null and not p.taken_back"
                        + " and not exists (select 1 from paper_proof b where b.entry_id = p.entry_id and b." + s.column + " is not null and b.taken_back and b.released_at is null) order by e.captured_at, p.entry_id",
                (rs, i) -> new Gone(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getBigDecimal(4), rs.getObject(5, LocalDate.class), rs.getInt(6), rs.getObject(7, UUID.class), rs.getString(8), rs.getObject(9, UUID.class), rs.getBigDecimal(10)),
                me.getOrgId(), o.id());
    }

    private String label(AppUser me, String key) {
        return jdbc.queryForList("select max(e.article_label) from site_entry e where e.org_id = ? and e.article_key = ?", String.class, me.getOrgId(), key).stream().filter(java.util.Objects::nonNull).findFirst().orElse("Article");
    }

    static String qty(BigDecimal v) { return new DecimalFormat("#,##0.####", DecimalFormatSymbols.getInstance(Locale.FRANCE)).format(v).replace('\u202f', ' ').replace('\u00a0', ' '); }
}
