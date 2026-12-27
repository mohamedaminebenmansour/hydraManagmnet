package tn.hydra.article;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.market.MarketAccess;
import tn.hydra.project.BordereauService;
import tn.hydra.project.ClientPrices;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * T240 « Ce prix ailleurs » (docs/modules/project/prix-ailleurs.md): what the same work, in the same words and the same unit, was sold and paid on the other chantiers.
 * Only the chantiers this person sees, and each side with the right of its own page. Read before a price is agreed; never used by a calculation.
 */
@Service
public class PriceElsewhere {

    /** side: SOLD to the client, or BOUGHT from a subcontractor; party and contractId: of a subcontractor. quantity: the size of the work, a price without it says little. */
    public record Row(String side, UUID projectId, String project, String party, UUID contractId, String designation, String unit, BigDecimal quantity, BigDecimal price, LocalDate day) {}

    /** sold, bought: this person reads that side. more: some older lines are not shown. */
    public record Page(boolean sold, boolean bought, List<Row> rows, boolean more) {}

    private static final int MOST = 30;

    /** The same words whatever the accents, the capitals, the spaces and the points. */
    private static String words(String column) {
        return "trim(regexp_replace(translate(lower(" + column + "), 'àâäéèêëîïôöùûüç', 'aaaeeeeiioouuuc'), '[^[:alnum:]]+', ' ', 'g'))";
    }

    private static final String MINE = """
            with mine as (
              select""" + " " + words("b.designation") + """
                     as words, lower(trim(coalesce(b.unit, b.unit_raw))) as unit from bordereau_line b join bordereau_version v on v.id = b.version_id
               where b.org_id = ? and v.project_id = ? and b.article_id = ? order by v.status = 'ACTIVE' desc, v.version_no desc limit 1)
            """;
    private static final String SOLD = """
            select 'SOLD' as side, p.id as project_id, p.name as project, null::text as party, null::uuid as contract_id, b.designation, coalesce(b.unit, b.unit_raw) as unit, b.quantity, b.unit_price as price, v.created_at::date as day
              from mine m join bordereau_line b on b.org_id = ? and lower(trim(coalesce(b.unit, b.unit_raw))) = m.unit and""" + " " + words("b.designation") + """
                   = m.words join bordereau_version v on v.id = b.version_id and v.status = 'ACTIVE' join project p on p.id = v.project_id
             where p.id <> ? and b.unit_price > 0 and not b.provisional and hydra_sees_project(p.id, ?, 'PROJECT_READ')
            """;
    private static final String BOUGHT = """
            select 'BOUGHT', p.id, p.name, t.name, c.id, l.designation, l.unit, l.quantity, l.unit_price, coalesce(c.signed_on, c.created_at::date)
              from mine m join sub_contract_line l on l.org_id = ? and lower(trim(l.unit)) = m.unit and""" + " " + words("l.designation") + """
                   = m.words join sub_contract c on c.id = l.contract_id and c.archived_at is null join project p on p.id = c.project_id join party t on t.id = c.party_id
             where p.id <> ? and l.unit_price > 0 and hydra_sees_project(p.id, ?, 'SUBCONTRACT_READ')
            """;

    private final JdbcTemplate jdbc;
    private final BordereauService bordereau;
    private final MarketAccess people;

    public PriceElsewhere(JdbcTemplate jdbc, BordereauService bordereau, MarketAccess people) {
        this.jdbc = jdbc;
        this.bordereau = bordereau;
        this.people = people;
    }

    @Transactional(readOnly = true)
    public Page read(Authentication auth, UUID projectId, UUID articleId) {
        bordereau.reader(auth, projectId);
        AppUser me = people.me(auth);
        boolean sold = ClientPrices.seen(auth), bought = people.has(me, "SUBCONTRACT_READ");
        if (!sold && !bought) return new Page(false, false, List.of(), false);
        List<Object> args = new ArrayList<>(List.of(me.getOrgId(), projectId, articleId));
        List<String> sides = new ArrayList<>();
        if (sold) sides.add(SOLD);
        if (bought) sides.add(BOUGHT);
        for (String ignored : sides) args.addAll(List.of(me.getOrgId(), projectId, me.getId()));
        List<Row> rows = jdbc.query(MINE + "select * from (" + String.join(" union all ", sides) + ") x order by day desc, project, price limit " + (MOST + 1),
                (rs, i) -> new Row(rs.getString(1), rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getObject(5, UUID.class), rs.getString(6), rs.getString(7), rs.getBigDecimal(8),
                        rs.getBigDecimal(9), rs.getDate(10).toLocalDate()), args.toArray());
        return new Page(sold, bought, rows.size() > MOST ? rows.subList(0, MOST) : rows, rows.size() > MOST);
    }
}
