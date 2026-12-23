package tn.hydra.market.claim;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.market.MarketAccess;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** R-54-12 (AR7): the limits and the interest rates a company writes itself. HYDRA knows no rate: it never guesses one. */
@Service
public class ClaimSettings {

    /** updateDays: between the offer and the order to start. yearDays: 360 or 365. minAmount: interest under it is not proposed. */
    public record Settings(int updateDays, int yearDays, BigDecimal minAmount, int answerDays, int version) {}

    public record RateRow(UUID id, LocalDate startsOn, BigDecimal rate) {}

    public record RateRequest(LocalDate startsOn, BigDecimal rate) {}

    private static final Settings FIRST = new Settings(120, 365, new BigDecimal("100.000"), 30, 0);

    private final JdbcTemplate jdbc;
    private final EventLogService audit;

    public ClaimSettings(JdbcTemplate jdbc, EventLogService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    public Settings of(UUID org) {
        return jdbc.query("select update_days, year_days, min_amount, answer_days, version from mkt_claim_setting where org_id = ?",
                (rs, n) -> new Settings(rs.getInt(1), rs.getInt(2), rs.getBigDecimal(3), rs.getInt(4), rs.getInt(5)), org).stream().findFirst().orElse(FIRST);
    }

    /** The newest first. */
    public List<RateRow> rates(UUID org) {
        return jdbc.query("select id, starts_on, rate from mkt_interest_rate where org_id = ? and cancelled_at is null order by starts_on desc",
                (rs, n) -> new RateRow(rs.getObject(1, UUID.class), rs.getObject(2, LocalDate.class), rs.getBigDecimal(3)), org);
    }

    @Transactional
    public void change(AppUser me, Settings s) {
        if (s.updateDays() < 0 || s.updateDays() > 3650) throw new BadRequestException("CLAIM_UPDATE_DAYS", "Le nombre de jours entre l'offre et l'ordre est entre 0 et 3 650.");
        if (s.yearDays() != 360 && s.yearDays() != 365) throw new BadRequestException("CLAIM_YEAR", "L'année compte 360 ou 365 jours.");
        if (s.answerDays() < 0 || s.answerDays() > 365) throw new BadRequestException("CLAIM_ANSWER_DAYS", "Un délai est un nombre de jours entre 0 et 365.");
        if (s.minAmount() == null || s.minAmount().signum() < 0) throw new BadRequestException("CLAIM_MIN", "Le montant minimum est zéro ou plus.");
        ClaimService.money(s.minAmount().signum() == 0 ? BigDecimal.ONE : s.minAmount(), "Le montant minimum");
        jdbc.update("insert into mkt_claim_setting (org_id) values (?) on conflict (org_id) do nothing", me.getOrgId());
        int done = jdbc.update("update mkt_claim_setting set update_days = ?, year_days = ?, min_amount = ?, answer_days = ?, version = version + 1, updated_by = ?, updated_at = now() where org_id = ? and version = ?",
                s.updateDays(), s.yearDays(), s.minAmount(), s.answerDays(), me.getId(), me.getOrgId(), s.version());
        if (done == 0) throw new BusinessRuleException("CLAIM_SETTINGS_CHANGED", "Une autre personne vient de changer ces règles. Rechargez la page, puis recommencez.");
        audit.log("CLAIM_SETTINGS_CHANGED", "mkt_claim_setting", me.getOrgId(), "{}");
    }

    @Transactional
    public void addRate(AppUser me, RateRequest r) {
        LocalDate today = LocalDate.now(MarketAccess.TUNIS);
        if (r.startsOn() == null || r.startsOn().isAfter(today.plusYears(1)) || r.startsOn().isBefore(today.minusYears(15))) throw new BadRequestException("RATE_DATE", "Vérifiez le premier jour de ce taux.");
        if (r.rate() == null || r.rate().signum() < 0 || r.rate().compareTo(BigDecimal.valueOf(100)) > 0 || r.rate().stripTrailingZeros().scale() > 3) {
            throw new BadRequestException("RATE_VALUE", "Le taux est un pourcentage par an entre 0 et 100, 3 décimales au plus.");
        }
        int done = jdbc.update("insert into mkt_interest_rate (org_id, starts_on, rate, created_by) values (?, ?, ?, ?) on conflict (org_id, starts_on) where cancelled_at is null do nothing",
                me.getOrgId(), r.startsOn(), r.rate(), me.getId());
        if (done == 0) throw new BusinessRuleException("RATE_EXISTS", "Un taux commence déjà ce jour-là : retirez-le d'abord.");
        audit.log("INTEREST_RATE_ADDED", "mkt_interest_rate", me.getOrgId(), "{\"from\":\"" + r.startsOn() + "\",\"rate\":" + r.rate().toPlainString() + "}");
    }

    @Transactional
    public void cancelRate(AppUser me, UUID id) {
        if (jdbc.update("update mkt_interest_rate set cancelled_at = now(), cancelled_by = ? where id = ? and org_id = ? and cancelled_at is null", me.getId(), id, me.getOrgId()) == 0) {
            throw new ResourceNotFoundException("RATE_NOT_FOUND", "Taux introuvable, ou déjà retiré.");
        }
        audit.log("INTEREST_RATE_REMOVED", "mkt_interest_rate", id, "{}");
    }
}
