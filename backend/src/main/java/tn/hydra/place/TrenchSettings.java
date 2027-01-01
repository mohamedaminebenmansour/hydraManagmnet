package tn.hydra.place;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** T378 (docs/modules/line/quantites.md TQ2): the width, the bed, the sand and the units: of the company, then a copy for each contract. */
@Service
public class TrenchSettings {

    /** Metres. bedWhere: ALL, ROCK. sandWhere: ROCK, ALL, SAID. Units: M, M3, null = the one of the article. */
    public record Sizes(BigDecimal widthMin, BigDecimal sideSpace, BigDecimal bed, String bedWhere, BigDecimal cover, String sandWhere, BigDecimal slope, BigDecimal swelling, String digUnit, String rockUnit, String sandUnit, String fillUnit) {}

    /** marketId, contractId: both null = the company. changed: a person changed this copy. */
    public record Book(UUID marketId, UUID contractId, String name, Sizes sizes, boolean changed, boolean canChange) {
        UUID id() { return marketId != null ? marketId : contractId; }
    }

    /** book: the contract with the client or the subcontract; null = the company. */
    public record Write(UUID projectId, UUID book, Sizes sizes) {}

    static final Sizes USUAL = new Sizes(new BigDecimal("0.60"), new BigDecimal("0.20"), new BigDecimal("0.10"), "ALL", new BigDecimal("0.10"), "ROCK", BigDecimal.ZERO, new BigDecimal("1.30"), null, null, null, null);
    private static final String COLUMNS = "t.width_min, t.side_space, t.bed, t.bed_where, t.cover, t.sand_where, t.slope, t.swelling, t.dig_unit, coalesce((select r.unit from lin_rock_price r where r.org_id = t.org_id and coalesce(r.market_id, r.contract_id) = coalesce(t.market_id, t.contract_id)), t.rock_unit), t.sand_unit, t.fill_unit";

    private final JdbcTemplate jdbc;
    private final PlaceAccess access;
    private final EventLogService audit;

    public TrenchSettings(JdbcTemplate jdbc, PlaceAccess access, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.audit = audit;
    }

    /** The company, then the contracts of this chantier that this person may read. */
    @Transactional(readOnly = true)
    public List<Book> of(AppUser me, UUID projectId) {
        UUID site = access.site(me, projectId);
        List<Book> out = new ArrayList<>();
        out.add(jdbc.query("select " + COLUMNS + " from lin_trench_setting t where t.org_id = ? and t.market_id is null and t.contract_id is null", (rs, i) -> new Book(null, null, "Réglage de l'entreprise", sizes(rs), true, owns(me)), me.getOrgId())
                .stream().findFirst().orElse(new Book(null, null, "Réglage de l'entreprise", USUAL, false, owns(me))));
        if (access.may(me, site, "MARKET_READ")) {
            boolean may = access.may(me, site, "MARKET_WRITE");
            out.addAll(jdbc.query("select " + COLUMNS + ", m.id, m.reference, t.updated_by from mkt_market m join lin_trench_setting t on t.market_id = m.id where m.org_id = ? and m.project_id = ? and m.archived_at is null order by m.created_at",
                    (rs, i) -> new Book(rs.getObject("id", UUID.class), null, "Client, marché " + rs.getString("reference"), sizes(rs), rs.getObject("updated_by") != null, may), me.getOrgId(), site));
        }
        if (access.may(me, site, "SUBCONTRACT_READ")) {
            boolean may = access.may(me, site, "SUBCONTRACT_WRITE");
            out.addAll(jdbc.query("select " + COLUMNS + ", c.id, c.reference, p.name, t.updated_by from sub_contract c join lin_trench_setting t on t.contract_id = c.id join party p on p.id = c.party_id where c.org_id = ? and c.project_id = ? and c.archived_at is null order by p.name, c.reference",
                    (rs, i) -> new Book(null, rs.getObject("id", UUID.class), rs.getString("name") + ", " + rs.getString("reference"), sizes(rs), rs.getObject("updated_by") != null, may), me.getOrgId(), site));
        }
        return out;
    }

    /** For a calculation, whoever asks: sizes are no secret, the contract is not named. */
    Sizes sizes(UUID org, UUID book) {
        return jdbc.query("select " + COLUMNS + " from lin_trench_setting t where t.org_id = ? and coalesce(t.market_id, t.contract_id) is not distinct from ?", (rs, i) -> sizes(rs), org, book).stream().findFirst().orElse(USUAL);
    }

    /** One of them; a contract that this person may not read does not exist. */
    Book one(AppUser me, UUID projectId, UUID book) {
        return of(me, projectId).stream().filter(b -> java.util.Objects.equals(b.id(), book)).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("CONTRACT_NOT_FOUND", "Contrat introuvable sur ce chantier."));
    }

    @Transactional
    public List<Book> change(AppUser me, Write w) {
        if (w == null || w.projectId() == null || w.sizes() == null) throw new BadRequestException("TRENCH_SIZES", "Écrivez les dimensions.");
        Book book = one(me, w.projectId(), w.book());
        if (!book.canChange()) throw new AccessDeniedException("Trench settings");
        Sizes s = w.sizes();
        check("La largeur", s.widthMin(), "0.20", "10"); check("L'espace de chaque côté", s.sideSpace(), "0", "5"); check("Le lit", s.bed(), "0", "1"); check("Le sable au-dessus du tuyau", s.cover(), "0", "2");
        check("L'ouverture des côtés", s.slope(), "0", "3"); check("Le foisonnement", s.swelling(), "1", "3");
        if (!List.of("ALL", "ROCK").contains(String.valueOf(s.bedWhere())) || !List.of("ROCK", "ALL", "SAID").contains(String.valueOf(s.sandWhere()))) throw new BadRequestException("TRENCH_WHERE", "Dites où va le lit et où va le sable.");
        for (String unit : Arrays.asList(s.digUnit(), s.rockUnit(), s.sandUnit(), s.fillUnit())) if (unit != null && !List.of("M", "M3").contains(unit)) throw new BadRequestException("TRENCH_UNIT", "L'unité est le mètre ou le m³.");
        if (book.id() != null && !java.util.Objects.equals(s.rockUnit(), book.sizes().rockUnit()) && !jdbc.queryForList("select 1 from lin_rock_price where org_id = ? and coalesce(market_id, contract_id) = ?", me.getOrgId(), book.id()).isEmpty())
            throw new BadRequestException("TRENCH_ROCK_UNIT", "L'unité du rocher vient de son prix dans ce contrat : changez le prix du rocher.");
        jdbc.update("""
                insert into lin_trench_setting (org_id, market_id, contract_id, width_min, side_space, bed, bed_where, cover, sand_where, slope, swelling, dig_unit, rock_unit, sand_unit, fill_unit, updated_by)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                on conflict (org_id, coalesce(market_id, contract_id, '00000000-0000-0000-0000-000000000000')) do update set width_min = excluded.width_min, side_space = excluded.side_space, bed = excluded.bed, bed_where = excluded.bed_where,
                  cover = excluded.cover, sand_where = excluded.sand_where, slope = excluded.slope, swelling = excluded.swelling, dig_unit = excluded.dig_unit, rock_unit = excluded.rock_unit, sand_unit = excluded.sand_unit,
                  fill_unit = excluded.fill_unit, updated_by = excluded.updated_by, updated_at = now()
                """, me.getOrgId(), book.marketId(), book.contractId(), s.widthMin(), s.sideSpace(), s.bed(), s.bedWhere(), s.cover(), s.sandWhere(), s.slope(), s.swelling(), s.digUnit(), s.rockUnit(), s.sandUnit(), s.fillUnit(), me.getId());
        audit.log("TRENCH_SETTING_CHANGED", "lin_trench_setting", w.book() == null ? me.getOrgId() : w.book(), "{}");
        return of(me, w.projectId());
    }

    private static void check(String what, BigDecimal v, String least, String most) {
        if (v == null || v.compareTo(new BigDecimal(least)) < 0 || v.compareTo(new BigDecimal(most)) > 0 || v.stripTrailingZeros().scale() > 2)
            throw new BadRequestException("TRENCH_SIZE", what + " : un nombre entre " + least.replace('.', ',') + " et " + most + ", avec deux chiffres après la virgule au plus.");
    }

    private boolean owns(AppUser me) { return Boolean.TRUE.equals(jdbc.queryForObject("select hydra_has_permission(?, 'ORG_SETTINGS')", Boolean.class, me.getId())); }

    private static Sizes sizes(ResultSet rs) throws SQLException {
        return new Sizes(rs.getBigDecimal(1), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getString(4), rs.getBigDecimal(5), rs.getString(6), rs.getBigDecimal(7), rs.getBigDecimal(8), rs.getString(9), rs.getString(10), rs.getString(11), rs.getString(12));
    }
}
