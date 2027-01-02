package tn.hydra.organization;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** T456 (docs/modules/platform/deux-entreprises.md DE2): what a new contract proposes in this company. A proposal only: each contract keeps what was written on it. */
@Service
public class UsualConditions {

    /** sub: with a subcontractor; market: with a client. subBackDays null = nothing proposed. */
    public record Usual(String subBasis, BigDecimal subRetention, BigDecimal subAdvanceCap, String subSupply, Integer subBackDays, BigDecimal marketRetention, String marketBase) {}

    private final JdbcTemplate jdbc;
    private final EventLogService audit;
    private final AppUserRepository users;

    public UsualConditions(JdbcTemplate jdbc, EventLogService audit, AppUserRepository users) {
        this.users = users;
        this.jdbc = jdbc;
        this.audit = audit;
    }

    AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(); }

    /** The values of the company, or those of HYDRA where it said nothing. */
    public static Usual of(JdbcTemplate jdbc, UUID org) {
        return jdbc.queryForObject("""
                select coalesce(c.usual_sub_basis, 'TTC'), coalesce(c.usual_sub_retention, 5), coalesce(c.usual_sub_advance_cap, 10), coalesce(c.usual_sub_supply, 'ASK'),
                       c.usual_sub_back_days, coalesce(c.usual_market_retention, 10), coalesce(c.usual_market_base, 'TTC')
                  from organization o left join company_profile c on c.org_id = o.id where o.id = ?
                """, (rs, n) -> new Usual(rs.getString(1), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getString(4), rs.getObject(5, Integer.class), rs.getBigDecimal(6), rs.getString(7)), org);
    }

    @Transactional(readOnly = true)
    public Usual read(AppUser me) { return of(jdbc, me.getOrgId()); }

    @Transactional
    public Usual change(AppUser me, Usual u) {
        if (!basis(u.subBasis()) || !basis(u.marketBase()) || u.subSupply() == null || !List.of("DEDUCT", "OFFERED", "ASK").contains(u.subSupply())) throw new BadRequestException("USUAL_INVALID", "Choisissez une valeur de la liste.");
        rate(u.subRetention(), 20, "La retenue d'un sous-traitant est entre 0 et 20 %.");
        rate(u.subAdvanceCap(), 50, "L'avance est entre 0 et 50 %.");
        rate(u.marketRetention(), 20, "La retenue du client est entre 0 et 20 %.");
        if (u.subBackDays() != null && (u.subBackDays() < 0 || u.subBackDays() > 3650)) throw new BadRequestException("USUAL_INVALID", "Les jours avant de rendre la retenue sont entre 0 et 3650.");
        if (jdbc.update("""
                update company_profile set usual_sub_basis = ?, usual_sub_retention = ?, usual_sub_advance_cap = ?, usual_sub_supply = ?, usual_sub_back_days = ?, usual_market_retention = ?,
                       usual_market_base = ?, updated_at = now(), updated_by = ? where org_id = ?
                """, u.subBasis(), u.subRetention(), u.subAdvanceCap(), u.subSupply(), u.subBackDays(), u.marketRetention(), u.marketBase(), me.getId(), me.getOrgId()) == 0) {
            throw new BusinessRuleException("COMPANY_PROFILE_MISSING", "Complétez d'abord la fiche Entreprise, puis ses conditions habituelles.");
        }
        audit.log("USUAL_CONDITIONS_CHANGED", "company_profile", me.getOrgId(), null);
        return read(me);
    }

    private static boolean basis(String b) { return "HT".equals(b) || "TTC".equals(b); }

    private static void rate(BigDecimal v, int max, String text) {
        if (v == null || v.signum() < 0 || v.compareTo(BigDecimal.valueOf(max)) > 0 || v.stripTrailingZeros().scale() > 2) throw new BadRequestException("USUAL_INVALID", text);
    }
}
