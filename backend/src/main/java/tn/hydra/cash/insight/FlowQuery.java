package tn.hydra.cash.insight;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.cash.count.BalanceVisibility;
import tn.hydra.cash.insight.FlowTree.Level;
import tn.hydra.cash.insight.FlowTree.Place;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** « Où va l'argent » (T28, D158): the law of the money and the tree, read from the view money_flow. Writes nothing. */
@Service
public class FlowQuery {

    /** proven: the part of the amount with a proof (MT7). todo: operations that still need someone (MT8). */
    public record Node(String key, String label, BigDecimal amount, BigDecimal proven, long operations, long todo, List<Node> children) {}

    /**
     * MT1. difference: (start + in − out) − (accounts + road), computed on two sides; 0 or something is wrong.
     * why: FILTER, PART (the person sees a part of the money), COUNT_FIRST (D154); then the amounts are absent.
     */
    public record Law(BigDecimal start, BigDecimal end, BigDecimal accounts, BigDecimal road, BigDecimal weOwe, BigDecimal difference, String why) {
        static Law absent(String why) { return new Law(null, null, null, null, null, null, why); }
    }

    public record Summary(BigDecimal in, BigDecimal out, BigDecimal transfers, Law law, List<Node> roots, LocalDate first, LocalDate last) {}

    /** lines: this place has no level below, the operations come now. */
    public record Branch(List<Node> nodes, long total, boolean lines) {}

    private record Group(String branch, Node node, LocalDate first, LocalDate last) {}

    static final int PAGE = 50;

    private static final String SUMS = """
            coalesce(sum(f.amount), 0) as amount, coalesce(sum(f.amount) filter (where f.proof in ('BANK', 'PAPER')), 0) as proven,
                   count(distinct f.movement_id) as operations, count(distinct f.movement_id) filter (where cardinality(f.todo) > 0) as todo
            """;

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final BalanceVisibility visibility;

    public FlowQuery(JdbcTemplate jdbc, AppUserRepository users, BalanceVisibility visibility) {
        this.jdbc = jdbc;
        this.users = users;
        this.visibility = visibility;
    }

    public AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }

    @Transactional(readOnly = true)
    public Summary summary(Authentication auth, FlowFilter f) {
        AppUser me = me(auth);
        FlowFilter.Where w = f.where(me);
        List<Group> groups = jdbc.query("select f.branch, f.grp, min(f.movement_date) as first_day, max(f.movement_date) as last_day, " + SUMS + FlowFilter.FROM + w.sql
                + " group by f.branch, f.grp order by array_position(array['REAL', 'BACK', 'INTERNAL'], f.grp)", (rs, i) -> {
            String branch = rs.getString("branch"), group = rs.getString("grp");
            return new Group(branch, node(rs, branch + "/" + group, FlowTree.group(branch, group)), rs.getDate("first_day").toLocalDate(), rs.getDate("last_day").toLocalDate());
        }, w.args.toArray());

        List<Node> roots = new ArrayList<>();
        for (String branch : List.of("IN", "OUT", "TRANSFER")) {
            List<Node> nodes = groups.stream().filter(g -> branch.equals(g.branch())).map(Group::node).toList();
            if (nodes.isEmpty()) continue;
            if ("TRANSFER".equals(branch)) roots.add(nodes.get(0));
            else roots.add(new Node(branch, FlowTree.root(branch), nodes.stream().map(Node::amount).reduce(BigDecimal.ZERO, BigDecimal::add),
                    nodes.stream().map(Node::proven).reduce(BigDecimal.ZERO, BigDecimal::add), nodes.stream().mapToLong(Node::operations).sum(),
                    nodes.stream().mapToLong(Node::todo).sum(), nodes));
        }
        BigDecimal in = of(roots, "IN"), out = of(roots, "OUT");
        return new Summary(in, out, of(roots, "TRANSFER/TRANSFER"), law(auth, me, f, in, out), roots,
                groups.stream().map(Group::first).min(LocalDate::compareTo).orElse(null), groups.stream().map(Group::last).max(LocalDate::compareTo).orElse(null));
    }

    /** One level of the tree, the biggest first (months in their order). */
    @Transactional(readOnly = true)
    public Branch branch(Authentication auth, FlowFilter f, String view, String path, int offset) {
        Place place = FlowTree.place(FlowTree.view(view), path);
        Level level = place.next();
        if (level == null) return new Branch(List.of(), 0, true);
        FlowFilter.Where w = f.where(me(auth));
        FlowTree.narrow(w, place);
        long[] total = {0};
        List<Node> nodes = jdbc.query("select " + level.key + " as k, " + (level.name == null ? "null::text" : level.name) + " as name, " + SUMS
                + ", count(*) over () as all_rows" + FlowFilter.FROM + w.sql + " group by 1 order by "
                + (level == Level.MONTH ? "1" : "abs(coalesce(sum(f.amount), 0)) desc, 2, 1") + " limit ? offset ?", (rs, i) -> {
            total[0] = rs.getLong("all_rows");
            String key = rs.getString("k");
            return node(rs, path + "/" + (key == null ? "-" : key), FlowTree.label(level, key, rs.getString("name")));
        }, w.with(PAGE, Math.max(0, offset)));
        return new Branch(nodes, total[0], false);
    }

    private Law law(Authentication auth, AppUser me, FlowFilter f, BigDecimal in, BigDecimal out) {
        if (f.narrowed()) return Law.absent("FILTER");
        if (!seesAll(me)) return Law.absent("PART");
        if (visibility.hidesOne(auth)) return Law.absent("COUNT_FIRST");
        // The start and the end come from the accounts, the entries and exits from the tree: two sides of the same law.
        Date from = Date.valueOf(f.from() == null ? LocalDate.of(1, 1, 1) : f.from());
        Date to = Date.valueOf(f.to() == null ? LocalDate.of(9999, 12, 31) : f.to());
        return jdbc.queryForObject("""
                select (select coalesce(sum(signed_amount), 0) from cash_pot_leg where org_id = ? and movement_date < ?)
                       + (select coalesce(sum(amount), 0) from money_road where org_id = ? and movement_date < ?),
                       (select coalesce(sum(signed_amount), 0) from cash_pot_leg where org_id = ? and movement_date <= ?),
                       (select coalesce(sum(amount), 0) from money_road where org_id = ? and movement_date <= ?),
                       (select coalesce(-sum(l.signed_amount), 0) from cash_pot_leg l join cash_pot p on p.id = l.pot_id and p.type = 'CURRENT'
                         where l.org_id = ? and l.movement_date <= ?)
                """, (rs, i) -> {
            BigDecimal start = rs.getBigDecimal(1), all = rs.getBigDecimal(2), road = rs.getBigDecimal(3), weOwe = rs.getBigDecimal(4), end = all.add(road);
            // D180: a debt to a partner is not money in the accounts: the two are said apart, the law keeps both.
            return new Law(start, end, all.add(weOwe), road, weOwe, start.add(in).subtract(out).subtract(end), null);
        }, me.getOrgId(), from, me.getOrgId(), from, me.getOrgId(), to, me.getOrgId(), to, me.getOrgId(), to);
    }

    /**
     * The law is true only for who sees all the money: with one hidden line it would look false.
     * With BANK_READ, a line without chantier is always seen (hydra_sees_money), so the question is asked once per chantier
     * that may carry money (a movement or an invoice of it), never once per operation. A chantier with only an invoice counts:
     * the law is then hidden a little more often, never shown wrong.
     */
    public boolean seesAll(AppUser me) {
        return Boolean.TRUE.equals(me.getIsOwner()) || Boolean.TRUE.equals(jdbc.queryForObject("""
                select hydra_has_permission(?, 'BANK_READ') and not exists (
                  select 1 from project p
                   where p.org_id = ? and not hydra_sees_project(p.id, ?, 'CASH_READ')
                     and (exists (select 1 from cash_movement m where m.org_id = p.org_id and m.project_id = p.id)
                          or exists (select 1 from facture f where f.org_id = p.org_id and f.project_id = p.id)))
                """, Boolean.class, me.getId(), me.getOrgId(), me.getId()));
    }

    private static Node node(ResultSet rs, String key, String label) throws SQLException {
        return new Node(key, label, rs.getBigDecimal("amount"), rs.getBigDecimal("proven"), rs.getLong("operations"), rs.getLong("todo"), List.of());
    }

    private static BigDecimal of(List<Node> roots, String key) {
        return roots.stream().filter(n -> key.equals(n.key())).map(Node::amount).findFirst().orElse(BigDecimal.ZERO);
    }
}
