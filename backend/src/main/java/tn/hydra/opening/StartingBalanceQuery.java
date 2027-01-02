package tn.hydra.opening;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import tn.hydra.common.ExcelTable;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * T118 (docs/modules/platform/soldes-de-depart.md): every balance copied from before HYDRA, and whether a person compared it with a paper.
 * It reads the four places where such a balance lives; it changes none of them.
 */
@Service
public class StartingBalanceQuery {

    public record Fact(String label, BigDecimal amount) {}

    /** target: the contract, the market or the pot. mayCheck: this person has the right and did not type it (the owner may anyway). */
    public record Row(String kind, UUID refId, int version, UUID target, String name, String project, LocalDate asOf, List<Fact> facts, String typedBy, OffsetDateTime typedAt,
                      boolean checked, String proof, String checkedBy, OffsetDateTime checkedAt, boolean mayCheck, boolean mayUndo) {}

    public record Page(List<Row> items, long total, int page, int size, long all, long unchecked) {}

    public record Waiting(long count, LocalDate oldest) {}

    private static final List<String> KINDS = List.of("SUB", "MARKET", "BOX", "BANK");

    /** One line per balance the person may read. The right is asked with the chantier, as in each module. */
    private static final String ROWS = """
            with me as (select ?::uuid as id, ?::uuid as org, ?::boolean as owner),
            src as (
              select 'SUB' as kind, a.id as ref, a.version as ver, c.id as target, c.project_id as project, null::uuid as pot, t.name || ' · ' || c.reference as name, a.period_end as as_of,
                     array[a.opening_paid, a.opening_supplied, a.opening_paid_for] as facts, a.validated_by as typed_by, a.validated_at as typed_at,
                     'SUBCONTRACT_READ' as reads, 'SUBCONTRACT_VALIDATE' as checks
                from me join sub_attachment a on a.org_id = me.org join sub_contract c on c.id = a.contract_id and c.archived_at is null join party t on t.id = c.party_id
               where a.opening and a.archived_at is null
              union all
              select 'MARKET', d.id, d.version, k.id, k.project_id, null, k.reference || ' · ' || t.name, d.period_end, array[d.opening_received, d.works_ht], d.issued_by, d.issued_at, 'MARKET_READ', 'MARKET_ISSUE'
                from me join mkt_decompte d on d.org_id = me.org join mkt_market k on k.id = d.market_id and k.archived_at is null join party t on t.id = k.party_id
               where d.opening and d.archived_at is null
              union all
              select 'BOX', g.id, 0, p.id, p.project_id, p.id, p.name, (g.decided_at at time zone 'Africa/Tunis')::date, array[g.amount], g.decided_by, g.decided_at, 'CASH_READ', 'CASH_GAP_DECIDE'
                from me join cash_gap g on g.org_id = me.org and g.decision = 'OPENING' join cash_pot p on p.id = g.pot_id
               where not exists (select 1 from cash_movement r where r.reverses_id = g.adjust_movement_id and r.status = 'POSTED')
              union all
              select 'BANK', s.id, 0, p.id, p.project_id, p.id, p.name, s.first_date, array[s.opening_balance], s.imported_by, s.imported_at, 'BANK_READ', 'BANK_RECONCILE'
                from me join cash_pot p on p.org_id = me.org and p.type = 'BANK'
                join lateral (select * from bank_statement b where b.org_id = p.org_id and b.pot_id = p.id order by b.imported_at limit 1) s on s.opening_balance is not null
               where (select l.balance from bank_line l where l.statement_id = s.id order by l.line_no limit 1) is null
              union all
              select case when p.type = 'BANK' then 'BANK' else 'BOX' end, m.id, 0, p.id, p.project_id, p.id, p.name, m.movement_date, array[case when m.movement_type = 'IN' then m.amount else -m.amount end], m.created_by, m.created_at,
                     case when p.type = 'BANK' then 'BANK_READ' else 'CASH_READ' end, case when p.type = 'BANK' then 'BANK_RECONCILE' else 'CASH_GAP_DECIDE' end
                from me join cash_movement m on m.org_id = me.org and m.status = 'POSTED' and m.money_kind = 'INTERNAL' and m.reverses_id is null and m.note like 'Solde écrit à la main%'
                join cash_pot p on p.id = coalesce(m.to_pot_id, m.from_pot_id)
               where not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED')
            ),
            seen as (
              select s.*, me.id as me, me.owner, me.owner or hydra_has_permission(me.id, s.checks)
                         and case when s.pot is null then hydra_sees_project(s.project, me.id, s.checks) else hydra_sees_pot(s.pot, me.id) end as may
                from src s cross join me
               where me.owner or hydra_has_permission(me.id, s.reads) and case when s.pot is null then hydra_sees_project(s.project, me.id, s.reads) else hydra_sees_pot(s.pot, me.id) end
            ),
            rows as (
              select v.*, j.name as project_name, coalesce(u.full_name, u.email) as typed_name, k.id as check_id, k.proof, coalesce(w.full_name, w.email) as checked_name, k.checked_at
                from seen v left join project j on j.id = v.project left join app_user u on u.id = v.typed_by
                left join starting_check k on k.kind = v.kind and k.ref_id = v.ref and k.ref_version = v.ver and k.undone_at is null left join app_user w on w.id = k.checked_by
            )
            """;
    private static final String MAY = "check_id is null and may and (owner or typed_by is distinct from me)";

    private final JdbcTemplate jdbc;

    private final AppUserRepository users;

    public StartingBalanceQuery(JdbcTemplate jdbc, AppUserRepository users) {
        this.jdbc = jdbc;
        this.users = users;
    }

    public AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(); }

    /** target: only the balance of this contract, market or pot. state: TODO or DONE. */
    public Page list(AppUser me, String kind, String state, UUID target, String q, int page, int size) {
        int p = Math.max(page, 0), s = Math.clamp(size, 1, 200);
        List<Object> args = args(me);
        String where = where(kind, state, target, q, args);
        List<Row> items = read(where + " order by check_id is not null, typed_at, name limit " + s + " offset " + (long) p * s, args);
        long total = jdbc.queryForObject(ROWS + "select count(*) from rows" + where, Long.class, args.toArray());
        return jdbc.queryForObject(ROWS + "select count(*), count(*) filter (where check_id is null) from rows", (rs, i) -> new Page(items, total, p, s, rs.getLong(1), rs.getLong(2)), args(me).toArray());
    }

    public byte[] export(AppUser me, String kind, String state, String q) {
        List<Object> args = args(me);
        List<Object[]> rows = read(where(kind, state, null, q, args) + " order by check_id is not null, typed_at, name limit 20000", args).stream()
                .map(r -> new Object[] {word(r.kind()), r.name(), r.project(), r.asOf(), r.facts().getFirst().label(), r.facts().getFirst().amount(), r.typedBy(), r.checked() ? "Vérifié" : "Non vérifié",
                        r.proof(), r.checkedBy()}).toList();
        return ExcelTable.write("Soldes de départ", new String[] {"Type", "Nom", "Chantier", "Situation au", "Montant de", "Montant", "Saisi par", "État", "Papier", "Vérifié par"}, rows);
    }

    /** For the home page: what this person can verify. */
    public Waiting waiting(AppUser me) {
        return jdbc.queryForObject(ROWS + "select count(*), min((typed_at at time zone 'Africa/Tunis')::date) from rows where " + MAY,
                (rs, i) -> new Waiting(rs.getLong(1), rs.getDate(2) == null ? null : rs.getDate(2).toLocalDate()), args(me).toArray());
    }

    Row one(AppUser me, String kind, UUID ref) {
        List<Object> args = args(me);
        args.add(kind);
        args.add(ref);
        return read(" where kind = ? and ref = ?", args).stream().findFirst().orElse(null);
    }

    private static List<Object> args(AppUser me) { return new ArrayList<>(Arrays.asList(me.getId(), me.getOrgId(), Boolean.TRUE.equals(me.getIsOwner()))); }

    private static String where(String kind, String state, UUID target, String q, List<Object> args) {
        StringBuilder w = new StringBuilder(" where true");
        if (kind != null && KINDS.contains(kind)) { w.append(" and kind = ?"); args.add(kind); }
        if ("TODO".equals(state)) w.append(" and check_id is null");
        if ("DONE".equals(state)) w.append(" and check_id is not null");
        if (target != null) { w.append(" and target = ?"); args.add(target); }
        if (q != null && !q.isBlank()) {
            w.append(" and lower(concat_ws(' ', name, project_name, typed_name, checked_name, proof)) like ?");
            args.add("%" + q.trim().toLowerCase(Locale.ROOT).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        return w.toString();
    }

    private List<Row> read(String tail, List<Object> args) {
        return jdbc.query(ROWS + "select kind, ref, ver, target, name, project_name, as_of, facts, typed_name, typed_at, check_id is not null, proof, checked_name, checked_at, " + MAY
                + ", check_id is not null and may from rows" + tail, (rs, i) -> {
            Date asOf = rs.getDate(7);
            return new Row(rs.getString(1), rs.getObject(2, UUID.class), rs.getInt(3), rs.getObject(4, UUID.class), rs.getString(5), rs.getString(6), asOf == null ? null : asOf.toLocalDate(),
                    facts(rs.getString(1), (BigDecimal[]) rs.getArray(8).getArray()), rs.getString(9), rs.getObject(10, OffsetDateTime.class), rs.getBoolean(11), rs.getString(12), rs.getString(13),
                    rs.getObject(14, OffsetDateTime.class), rs.getBoolean(15), rs.getBoolean(16));
        }, args.toArray());
    }

    /** The first one is the balance itself. */
    private static List<Fact> facts(String kind, BigDecimal[] v) {
        return switch (kind) {
            case "SUB" -> List.of(new Fact("Déjà payé", v[0]), new Fact("Fourni par nous", v[1]), new Fact("Payé à sa place", v[2]));
            case "MARKET" -> List.of(new Fact("Déjà encaissé", v[0]), new Fact("Travaux déjà faits (HT)", v[1]));
            case "BOX" -> List.of(new Fact("Solde de la caisse", v[0]));
            default -> List.of(new Fact("Solde avant la première ligne", v[0]));
        };
    }

    private static String word(String kind) { return switch (kind) { case "SUB" -> "Sous-traitant"; case "MARKET" -> "Marché client"; case "BOX" -> "Caisse"; default -> "Banque"; }; }
}
