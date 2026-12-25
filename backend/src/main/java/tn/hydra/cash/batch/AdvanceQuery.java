package tn.hydra.cash.batch;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.cash.alert.AlertRules;
import tn.hydra.common.ExcelTable;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * T25 (docs/modules/cash/caisse-chantier.md CB9): the advances still open, per person. One source, the view money_flow (D158), limited by
 * hydra_sees_money like every list of money. The advance of a subcontractor is repaid on his contract (T167, AV6): it is not here. What came back pays the oldest advance first (same rule as the alert ADVANCE).
 */
@Component
public class AdvanceQuery {

    /** since: the oldest advance not yet covered; null when nothing is open. draftId: the relevé of this person being prepared. */
    public record Person(UUID partyId, String name, BigDecimal given, BigDecimal returned, BigDecimal justified, BigDecimal open,
                         LocalDate since, Long days, boolean late, UUID draftId) {}

    public record Page(List<Person> items, long total, BigDecimal openTotal, long late, int lateDays) {}

    /** kind: GIVEN, RETURNED, JUSTIFIED. A reversal is negative. */
    public record Move(LocalDate date, String number, String kind, String label, BigDecimal amount, UUID movementId, UUID batchId, String batchNumber) {}

    public record One(Person person, List<Move> moves, int lateDays, boolean canJustify, boolean canReceive) {}

    private static final String FLOW = """
            with a as (
              select f.party_id, f.movement_id, f.movement_date, f.branch, f.amount, f.number, f.label, bl.batch_id, xb.number as batch_number
                from money_flow f
                join cash_movement cm on cm.id = f.movement_id
                left join cash_batch_line bl on bl.back_movement_id = coalesce(cm.reverses_id, cm.id)
                left join cash_batch xb on xb.id = bl.batch_id
               where f.org_id = ? and f.money_kind = 'ADVANCE' and f.party_id is not null and f.branch in ('IN', 'OUT')
                 and not exists (select 1 from sub_contract sc where sc.org_id = f.org_id and sc.party_id = f.party_id and sc.project_id = cm.project_id and sc.archived_at is null)
                 and hydra_sees_money(f.right_project_id, f.from_pot_id, f.to_pot_id, f.created_by, ?)
            ),
            """;

    private static final String PEOPLE = FLOW + """
            s as (select party_id,
                         coalesce(sum(amount) filter (where branch = 'OUT'), 0) as given,
                         coalesce(sum(amount) filter (where branch = 'IN' and batch_id is null), 0) as returned,
                         coalesce(sum(amount) filter (where branch = 'IN' and batch_id is not null), 0) as justified
                    from a group by party_id),
            g as (select party_id, movement_date, sum(amount) over (partition by party_id order by movement_date, movement_id) as so_far
                    from a where branch = 'OUT')
            select t.id, t.name, s.given, s.returned, s.justified, s.given - s.returned - s.justified as open,
                   (select min(g.movement_date) from g where g.party_id = s.party_id and g.so_far > s.returned + s.justified) as since,
                   (select b.id from cash_batch b where b.party_id = s.party_id and b.status = 'DRAFT' and b.kind = 'ADVANCE') as draft_id
              from s join party t on t.id = s.party_id
            """;

    private final JdbcTemplate jdbc;
    private final BatchQuery batches;
    private final AlertRules rules;

    public AdvanceQuery(JdbcTemplate jdbc, BatchQuery batches, AlertRules rules) {
        this.jdbc = jdbc;
        this.batches = batches;
        this.rules = rules;
    }

    /** state: OPEN (default), LATE, CLOSED or ALL. */
    @Transactional(readOnly = true)
    public Page list(Authentication auth, String state, String q, int page, int size) {
        AppUser me = batches.me(auth);
        int days = rules.advanceDays(me.getOrgId());
        List<Person> all = people(me, state, q, null, days);
        int from = Math.min(Math.max(page, 0) * size, all.size());
        return new Page(all.subList(from, Math.min(from + size, all.size())), all.size(),
                all.stream().map(Person::open).reduce(BigDecimal.ZERO, BigDecimal::add), all.stream().filter(Person::late).count(), days);
    }

    @Transactional(readOnly = true)
    public byte[] export(Authentication auth, String state, String q) {
        AppUser me = batches.me(auth);
        List<Object[]> rows = new ArrayList<>();
        for (Person p : people(me, state, q, null, rules.advanceDays(me.getOrgId()))) {
            rows.add(new Object[] {p.name(), p.given(), p.returned(), p.justified(), p.open(), p.since(), p.days(), p.open().signum() <= 0 ? "Soldée" : p.late() ? "En retard" : "À jour"});
        }
        return ExcelTable.write("Avances ouvertes", new String[] {"Personne", "Donné", "Rendu", "Justifié", "Ouvert", "Depuis", "Jours", "État"}, rows);
    }

    @Transactional(readOnly = true)
    public One one(Authentication auth, UUID partyId) {
        AppUser me = batches.me(auth);
        int days = rules.advanceDays(me.getOrgId());
        Person p = people(me, "ALL", null, partyId, days).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("ADVANCE_NOT_FOUND", "Aucune avance pour cette personne"));
        List<Move> moves = jdbc.query(FLOW + """
                moves as (select 1)
                select a.movement_date, a.number, case when a.branch = 'OUT' then 'GIVEN' when a.batch_id is null then 'RETURNED' else 'JUSTIFIED' end,
                       a.label, a.amount, a.movement_id, a.batch_id, a.batch_number
                  from a where a.party_id = ? order by a.movement_date desc, a.number desc nulls last
                """, (rs, i) -> new Move(rs.getDate(1).toLocalDate(), rs.getString(2), rs.getString(3), rs.getString(4), rs.getBigDecimal(5),
                rs.getObject(6, UUID.class), rs.getObject(7, UUID.class), rs.getString(8)), me.getOrgId(), me.getId(), partyId);
        return new One(p, moves, days, p.open().signum() > 0 && BatchQuery.can(auth, "PERM_CASH_DRAFT"),
                p.open().signum() > 0 && BatchQuery.can(auth, "PERM_CASH_DRAFT"));
    }

    /** T38 (ADVANCE_CAP): the open advances this person may see, for « Deux preuves ». Same rows as the page. */
    @Transactional(readOnly = true)
    public List<Person> open(AppUser me) {
        return people(me, "OPEN", null, null, rules.advanceDays(me.getOrgId()));
    }

    private List<Person> people(AppUser me, String state, String q, UUID partyId, int days) {
        StringBuilder w = new StringBuilder(" where true");
        List<Object> args = new ArrayList<>(List.of(me.getOrgId(), me.getId()));
        if ("CLOSED".equals(state)) w.append(" and s.given - s.returned - s.justified <= 0");
        else if (!"ALL".equals(state)) w.append(" and s.given - s.returned - s.justified > 0");
        String words = BatchQuery.blank(q);
        if (words != null) {
            w.append(" and t.name ilike ?");
            args.add("%" + words.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%");
        }
        if (partyId != null) { w.append(" and t.id = ?"); args.add(partyId); }
        LocalDate today = LocalDate.now(BatchWords.TUNIS);
        List<Person> found = jdbc.query(PEOPLE + w + " order by open desc, t.name", (rs, i) -> {
            Date since = rs.getDate("since");
            BigDecimal open = rs.getBigDecimal("open");
            LocalDate d = since == null || open.signum() <= 0 ? null : since.toLocalDate();
            Long age = d == null ? null : ChronoUnit.DAYS.between(d, today);
            return new Person(rs.getObject("id", UUID.class), rs.getString("name"), rs.getBigDecimal("given"), rs.getBigDecimal("returned"),
                    rs.getBigDecimal("justified"), open, d, age, age != null && age > days, rs.getObject("draft_id", UUID.class));
        }, args.toArray());
        return "LATE".equals(state) ? found.stream().filter(Person::late).toList() : found;
    }
}
