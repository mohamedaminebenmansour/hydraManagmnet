package tn.hydra.cash.count;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.common.ExcelTable;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** V1.4: the lists « Comptages » and « Écarts », filtered by the server, with the total of the rows and Excel export. */
@Service
public class CashCountQuery {

    /** q: number, box or person. from / to: day of the count or of the gap. */
    public record Filter(UUID potId, String state, String kind, LocalDate from, LocalDate to, String q) {}

    /** toSign: the signature that waits for the person who reads (HOLDER, HANDOVER) or null. waiting (T451): tickets sent and not checked that day, already off « expected ». */
    public record CountRow(UUID id, String number, String kind, String status, UUID potId, String potName,
                           String holderName, String countedByName, Instant countedAt, BigDecimal counted,
                           BigDecimal expected, BigDecimal gap, String denominations, String lastNumber, String note,
                           String signature, String signNote, String handoverToName, boolean handoverSigned,
                           String toSign, String requestNote, boolean canCancel, BigDecimal waiting) {}

    public record CountPage(List<CountRow> items, long total, BigDecimal totalGap, int page, int size) {}

    public record GapRow(UUID id, String source, String reference, UUID potId, String potName, UUID holderId,
                         String holderName, BigDecimal amount, String state, Instant createdAt, String explanation,
                         String decision, String decisionNote, String chargedToName, boolean automatic,
                         String decidedByName, Instant decidedAt, boolean firstCount, boolean mine) {}

    /** missing and surplus are apart (ESP-04): one does not hide the other. */
    public record GapPage(List<GapRow> items, long total, BigDecimal missing, BigDecimal surplus, int page, int size) {}

    private static final int MAX_EXPORT = 20_000;
    private static final Set<String> GAP_STATES = Set.of("OPEN", "DECIDED", "REPLACED");
    private static final Map<String, String> DECISIONS = Map.of("COMPANY", "Coût de la société",
            "HOLDER", "À la charge d'une personne", "EXPLAINED", "Expliqué (pièce à saisir)",
            "OPENING", "Solde de départ", "RECEIVED", "Arrivé plus tard", "RETURNED", "Rendu à l'envoyeur");

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;

    public CashCountQuery(JdbcTemplate jdbc, AppUserRepository users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    public CountPage counts(Authentication auth, Filter f, int page, int size) {
        AppUser me = me(auth);
        List<Object> args = new ArrayList<>();
        String sql = countSql(me, f, args);
        Object[] t = jdbc.queryForObject("select count(*), coalesce(sum(gap_amount), 0) from (" + sql + ") x",
                (rs, i) -> new Object[] {rs.getLong(1), rs.getBigDecimal(2)}, args.toArray());
        int p = Math.max(page, 0);
        int s = size <= 0 || size > 200 ? 50 : size;
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(s);
        pageArgs.add((long) p * s);
        List<CountRow> rows = jdbc.query(sql + " order by coalesce(c.counted_at, c.requested_at) desc, c.id limit ? offset ?",
                (rs, i) -> countRow(rs, me), pageArgs.toArray());
        return new CountPage(rows, (Long) t[0], (BigDecimal) t[1], p, s);
    }

    public byte[] exportCounts(Authentication auth, Filter f) {
        AppUser me = me(auth);
        List<Object> args = new ArrayList<>();
        String sql = countSql(me, f, args) + " order by coalesce(c.counted_at, c.requested_at) desc, c.id limit " + MAX_EXPORT;
        List<Object[]> rows = new ArrayList<>();
        for (CountRow r : jdbc.query(sql, (rs, i) -> countRow(rs, me), args.toArray())) {
            rows.add(new Object[] {r.number(), day(r.countedAt()), r.potName(), kindLabel(r), r.holderName(),
                    r.countedByName(), r.counted(), r.expected(), r.waiting(), r.gap(), r.lastNumber(), signatureLabel(r.signature()),
                    r.handoverToName(), r.note()});
        }
        return ExcelTable.write("Comptages", new String[] {"N° PV", "Date", "Caisse", "Type", "Détenteur", "Compté par",
                "Compté", "Attendu", "Tickets en attente (déjà déduits)", "Écart", "Dernière opération", "Signature", "Remise à", "Remarque"}, rows);
    }

    public GapPage gaps(Authentication auth, Filter f, int page, int size) {
        AppUser me = me(auth);
        List<Object> args = new ArrayList<>();
        String sql = gapSql(me, f, args);
        Object[] t = jdbc.queryForObject("""
                select count(*), coalesce(sum(-amount) filter (where amount < 0), 0),
                       coalesce(sum(amount) filter (where amount > 0), 0) from (""" + sql + ") x",
                (rs, i) -> new Object[] {rs.getLong(1), rs.getBigDecimal(2), rs.getBigDecimal(3)}, args.toArray());
        int p = Math.max(page, 0);
        int s = size <= 0 || size > 200 ? 50 : size;
        List<Object> pageArgs = new ArrayList<>(args);
        pageArgs.add(s);
        pageArgs.add((long) p * s);
        List<GapRow> rows = jdbc.query(sql + " order by (g.status = 'OPEN') desc, g.created_at desc, g.id limit ? offset ?",
                (rs, i) -> gapRow(rs, me), pageArgs.toArray());
        return new GapPage(rows, (Long) t[0], (BigDecimal) t[1], (BigDecimal) t[2], p, s);
    }

    public byte[] exportGaps(Authentication auth, Filter f) {
        AppUser me = me(auth);
        List<Object> args = new ArrayList<>();
        String sql = gapSql(me, f, args) + " order by (g.status = 'OPEN') desc, g.created_at desc, g.id limit " + MAX_EXPORT;
        List<Object[]> rows = new ArrayList<>();
        for (GapRow r : jdbc.query(sql, (rs, i) -> gapRow(rs, me), args.toArray())) {
            rows.add(new Object[] {r.reference(), day(r.createdAt()), r.potName(),
                    "COUNT".equals(r.source()) ? "Comptage" : "Argent reçu en partie", r.holderName(), r.amount(),
                    switch (r.state()) { case "OPEN" -> "À décider"; case "DECIDED" -> "Décidé"; default -> "Remplacé"; },
                    r.explanation(), r.decision() == null ? null : DECISIONS.get(r.decision()), r.chargedToName(),
                    r.decisionNote(), r.automatic() ? "Automatique (sous la tolérance)" : r.decidedByName(),
                    day(r.decidedAt())});
        }
        return ExcelTable.write("Écarts", new String[] {"Référence", "Date", "Caisse", "Origine", "Détenteur", "Écart",
                "État", "Explication du détenteur", "Décision", "À la charge de", "Motif", "Décidé par", "Décidé le"}, rows);
    }

    private static String countSql(AppUser me, Filter f, List<Object> args) {
        StringBuilder s = new StringBuilder("""
                select c.*, p.name as pot_name, coalesce(h.full_name, h.email) as holder_name,
                       coalesce(b.full_name, b.email, a.full_name, a.email) as counted_by_name,
                       coalesce(n.full_name, n.email) as handover_name
                  from cash_count c
                  join cash_pot p on p.id = c.pot_id
                  left join app_user h on h.id = c.holder_id
                  left join app_user b on b.id = c.counted_by
                  left join app_user a on a.id = c.assigned_to
                  left join app_user n on n.id = c.handover_to
                 where c.org_id = ?
                """);
        args.add(me.getOrgId());
        if (!owner(me)) {
            // A surprise count that was not made yet is secret: only who asked and who must count see it.
            s.append("""
                     and (c.status = 'COUNTED' or c.requested_by = ? or c.assigned_to = ?)
                     and (c.assigned_to = ? or hydra_sees_pot(p.id, ?))
                    """);
            for (int i = 0; i < 4; i++) args.add(me.getId());
        }
        if (f.potId() != null) { s.append(" and c.pot_id = ?"); args.add(f.potId()); }
        if (f.kind() != null && !f.kind().isBlank()) {
            s.append(" and c.kind = ?");
            args.add(oneOf(f.kind(), Set.of("REGULAR", "SURPRISE"), "Type inconnu : "));
        }
        if (f.state() != null && !f.state().isBlank()) {
            switch (oneOf(f.state(), Set.of("GAP", "TO_SIGN", "REQUESTED"), "État inconnu : ")) {
                case "GAP" -> s.append(" and c.gap_amount <> 0");
                case "REQUESTED" -> s.append(" and c.status = 'REQUESTED'");
                default -> s.append("""
                         and c.status = 'COUNTED' and (c.holder_id <> c.counted_by and c.signed_at is null
                              or c.handover_to is not null and c.handover_signed_at is null)
                        """);
            }
        }
        period(s, args, "coalesce(c.counted_at, c.requested_at)", f);
        search(s, args, f.q(), "c.number", "p.name", "h.full_name", "b.full_name");
        return s.toString();
    }

    private static String gapSql(AppUser me, Filter f, List<Object> args) {
        StringBuilder s = new StringBuilder("""
                select g.*, p.name as pot_name, coalesce(c.number, m.number) as reference,
                       coalesce(h.full_name, h.email) as holder_name, coalesce(o.full_name, o.email) as charged_name,
                       coalesce(d.full_name, d.email) as decided_name,
                       (g.source = 'COUNT' and (select count(*) from cash_count z
                                                 where z.pot_id = g.pot_id and z.status = 'COUNTED') = 1) as first_count
                  from cash_gap g
                  join cash_pot p on p.id = g.pot_id
                  left join cash_count c on c.id = g.count_id
                  left join cash_movement m on m.id = g.movement_id
                  left join app_user h on h.id = g.holder_id
                  left join app_user o on o.id = g.charged_to
                  left join app_user d on d.id = g.decided_by
                 where g.org_id = ?
                """);
        args.add(me.getOrgId());
        if (!owner(me)) {
            s.append(" and hydra_sees_pot(p.id, ?)");
            args.add(me.getId());
        }
        if (f.potId() != null) { s.append(" and g.pot_id = ?"); args.add(f.potId()); }
        if (f.state() != null && !f.state().isBlank()) {
            s.append(" and g.status = ?");
            args.add(oneOf(f.state(), GAP_STATES, "État inconnu : "));
        } else {
            s.append(" and g.status <> 'REPLACED'");
        }
        if (f.kind() != null && !f.kind().isBlank()) {
            s.append(" and g.decision = ?");
            args.add(oneOf(f.kind(), DECISIONS.keySet(), "Décision inconnue : "));
        }
        period(s, args, "g.created_at", f);
        search(s, args, f.q(), "c.number", "m.number", "p.name", "h.full_name", "o.full_name");
        return s.toString();
    }

    private static void period(StringBuilder s, List<Object> args, String column, Filter f) {
        if (f.from() != null) { s.append(" and ").append(column).append(" >= ?::date"); args.add(f.from().toString()); }
        if (f.to() != null) { s.append(" and ").append(column).append(" < ?::date"); args.add(f.to().plusDays(1).toString()); }
    }

    private static void search(StringBuilder s, List<Object> args, String q, String... columns) {
        if (q == null || q.isBlank()) return;
        s.append(" and lower(concat_ws(' ', ").append(String.join(", ", columns)).append(")) like ?");
        args.add("%" + q.trim().toLowerCase(Locale.ROOT)
                .replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
    }

    private static String oneOf(String raw, Set<String> known, String message) {
        String v = raw.trim().toUpperCase(Locale.ROOT);
        if (!known.contains(v)) throw new BadRequestException("FILTER_UNKNOWN", message + raw);
        return v;
    }

    private static CountRow countRow(ResultSet rs, AppUser me) throws SQLException {
        UUID holder = rs.getObject("holder_id", UUID.class);
        UUID by = rs.getObject("counted_by", UUID.class);
        UUID next = rs.getObject("handover_to", UUID.class);
        boolean counted = "COUNTED".equals(rs.getString("status"));
        boolean signed = rs.getTimestamp("signed_at") != null;
        boolean agreed = rs.getBoolean("sign_agreed");
        boolean nextSigned = rs.getTimestamp("handover_signed_at") != null;
        // Counting one's own box is signing it.
        String signature = !counted || holder == null ? null : holder.equals(by) ? "SELF"
                : !signed ? "WAITING" : agreed ? "AGREED" : "DISPUTED";
        String toSign = counted && me.getId().equals(next) && !nextSigned ? "HANDOVER"
                : "WAITING".equals(signature) && me.getId().equals(holder) ? "HOLDER" : null;
        return new CountRow(rs.getObject("id", UUID.class), rs.getString("number"), rs.getString("kind"),
                rs.getString("status"), rs.getObject("pot_id", UUID.class), rs.getString("pot_name"),
                rs.getString("holder_name"), rs.getString("counted_by_name"),
                CashCountService.instant(rs.getTimestamp("counted_at")), rs.getBigDecimal("counted_amount"),
                rs.getBigDecimal("expected_amount"), rs.getBigDecimal("gap_amount"), rs.getString("denominations"),
                rs.getString("last_number"), rs.getString("note"), signature, rs.getString("sign_note"),
                rs.getString("handover_name"), nextSigned, toSign, rs.getString("request_note"),
                "REQUESTED".equals(rs.getString("status"))
                        && (owner(me) || me.getId().equals(rs.getObject("requested_by", UUID.class))), rs.getBigDecimal("waiting_amount"));
    }

    private static GapRow gapRow(ResultSet rs, AppUser me) throws SQLException {
        UUID holder = rs.getObject("holder_id", UUID.class);
        return new GapRow(rs.getObject("id", UUID.class), rs.getString("source"), rs.getString("reference"),
                rs.getObject("pot_id", UUID.class), rs.getString("pot_name"), holder, rs.getString("holder_name"),
                rs.getBigDecimal("amount"), rs.getString("status"),
                CashCountService.instant(rs.getTimestamp("created_at")), rs.getString("explanation"),
                rs.getString("decision"), rs.getString("decision_note"), rs.getString("charged_name"),
                rs.getBoolean("automatic"), rs.getString("decided_name"),
                CashCountService.instant(rs.getTimestamp("decided_at")), rs.getBoolean("first_count"),
                me.getId().equals(holder));
    }

    private static String kindLabel(CountRow r) {
        return "REQUESTED".equals(r.status()) ? "Comptage surprise demandé" : "CANCELLED".equals(r.status())
                ? "Demande annulée" : "SURPRISE".equals(r.kind()) ? "Comptage surprise" : "Comptage du détenteur";
    }

    private static String signatureLabel(String s) {
        return s == null ? null : switch (s) {
            case "SELF" -> "Compté par le détenteur";
            case "AGREED" -> "Signé, d'accord";
            case "DISPUTED" -> "Signé, pas d'accord";
            default -> "À signer";
        };
    }

    private static LocalDate day(Instant i) {
        return i == null ? null : LocalDate.ofInstant(i, ZoneId.systemDefault());
    }

    private static boolean owner(AppUser me) {
        return Boolean.TRUE.equals(me.getIsOwner());
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }
}
