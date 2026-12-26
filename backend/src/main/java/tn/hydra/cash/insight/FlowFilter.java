package tn.hydra.cash.insight;

import org.springframework.format.annotation.DateTimeFormat;
import tn.hydra.cash.ledger.MoneySight;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;

import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * The one filter of « Où va l'argent » (MT2): the same for the tree, the flat list, the totals and the Excel file.
 * todo: « true » = only the lines that still need someone (no proof, no nature, no third party, no chantier); « paper » = cash without a paper;
 * « source » = payments without a source nor a reason, « unsourced » = the same with those that only have a reason (T57).
 */
public record FlowFilter(@DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from, @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                         String branch, UUID projectId, UUID potId, String todo, String q) {

    public static final String NO_PAPER = "paper", NO_SOURCE = "source", UNSOURCED = "unsourced";
    private static final Set<String> BRANCHES = Set.of("IN", "OUT", "TRANSFER");

    /**
     * T187: `offset 0` makes the database read the money of the company once, then choose. Without it, a condition on the proof made it guess ten lines
     * where there are thousands, and compare each payment with every other: twice the company, four times the wait.
     */
    private static final String FLOW = " from (select * from money_flow f where f.org_id = ?%s offset 0) f\n";

    /** The names used by every condition below. */
    private static final String NAMES = """
             left join project p on p.id = f.project_id
             left join party t on t.id = f.party_id
             left join cash_pot a on a.id = f.from_pot_id
             left join cash_pot b on b.id = f.to_pot_id
            """;

    /** « from … where … » with its parameters, for a count made elsewhere on the very same lines (T29). */
    public record Lines(String sql, Object[] args) {}

    public Lines lines(AppUser me) {
        Where w = where(me);
        return new Lines(w.from(), w.args.toArray());
    }

    /** Anything but the dates: the law of the money speaks of all the accounts, so it is not shown then. */
    boolean narrowed() {
        return given(branch) || projectId != null || potId != null || given(todo) || given(q);
    }

    /** A condition with its parameters, ready to be completed by the path of the tree. */
    static final class Where {
        private final String flow, inside;
        final StringBuilder sql = new StringBuilder(" where true");
        final List<Object> args = new ArrayList<>();

        /** dates: the only conditions read with the money itself. */
        Where() { this(""); }

        private Where(String dates) {
            inside = dates;
            flow = FLOW.formatted(dates);
        }

        String from() { return flow + NAMES + sql; }

        /** T211: the same lines, of these payments only: read with the money itself, so nothing is worked out for the others. */
        Where of(List<UUID> payments) {
            Where w = new Where(inside + " and f.movement_id = any (?::uuid[])");
            w.sql.setLength(0);
            w.sql.append(sql);
            w.args.addAll(args);
            w.args.add(1 + (int) inside.chars().filter(c -> c == '?').count(), payments.stream().map(UUID::toString).collect(Collectors.joining(",", "{", "}")));
            return w;
        }

        Where and(String condition, Object... values) {
            sql.append(" and ").append(condition);
            args.addAll(List.of(values));
            return this;
        }

        Object[] with(Object... more) {
            List<Object> all = new ArrayList<>(args);
            all.addAll(List.of(more));
            return all.toArray();
        }
    }

    Where where(AppUser me) {
        Where w = new Where((from == null ? "" : " and f.movement_date >= ?") + (to == null ? "" : " and f.movement_date <= ?"));
        w.args.add(me.getOrgId());
        if (from != null) w.args.add(Date.valueOf(from));
        if (to != null) w.args.add(Date.valueOf(to));
        if (!Boolean.TRUE.equals(me.getIsOwner())) {
            w.and(MoneySight.sql("f.right_project_id", "f"), MoneySight.args(me).toArray());
        }
        if (given(branch)) {
            if (!BRANCHES.contains(branch)) throw new BadRequestException("FILTER_UNKNOWN", "Filtre inconnu : " + branch);
            w.and("f.branch = ?", branch);
        }
        if (projectId != null) w.and("f.project_id = ?", projectId);
        if (potId != null) w.and("? in (f.from_pot_id, f.to_pot_id)", potId);
        if (given(todo)) {
            switch (todo) {
                case "true" -> w.and("cardinality(f.todo) > 0");
                case NO_PAPER -> w.and("f.proof = 'NONE' and f.grp <> 'INTERNAL' and 'BANK' not in (coalesce(a.type, ''), coalesce(b.type, ''))");
                case NO_SOURCE -> w.and("f.source = 'NONE'");
                case UNSOURCED -> w.and("f.source in ('NONE', 'REASON')");
                default -> throw new BadRequestException("FILTER_UNKNOWN", "Filtre inconnu : " + todo);
            }
        }
        if (given(q)) {
            w.and("lower(concat_ws(' ', f.number, f.label, t.name, p.name)) like ?",
                    "%" + q.trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        return w;
    }

    private static boolean given(String s) {
        return s != null && !s.isBlank();
    }
}
