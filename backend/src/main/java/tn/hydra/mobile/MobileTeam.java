package tn.hydra.mobile;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.exception.BadRequestException;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.field.SiteDayQuery;
import tn.hydra.field.SiteDayService;
import tn.hydra.field.SiteDayService.NewLine;
import tn.hydra.field.SiteEntryIntake.FromPhone;
import tn.hydra.field.SiteEntryQuery;
import tn.hydra.mobile.MobileEntry.Entry;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * T130 (SV11): « Équipe du jour » said on the phone writes the sheet of the day (T59), with the rules of the office page. The phone says the
 * people only: machines, note, quantities and names already on the sheet stay (PT-12); its count stays in site_day_phone.
 */
@Service
public class MobileTeam {

    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    private final JdbcTemplate jdbc;
    private final SiteEntryQuery entries;
    private final SiteDayQuery days;
    private final SiteDayService service;

    public MobileTeam(JdbcTemplate jdbc, SiteEntryQuery entries, SiteDayQuery days, SiteDayService service) {
        this.jdbc = jdbc;
        this.entries = entries;
        this.days = days;
        this.service = service;
    }

    /** False: this person sent it before. */
    @Transactional
    public boolean receive(Authentication auth, Entry e, FromPhone from) {
        AppUser me = entries.me(auth);
        if (e.projectId() == null) throw new BadRequestException("PROJECT_REQUIRED", "Choisissez un chantier.");
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "site_day:" + e.projectId());
        List<UUID> before = jdbc.queryForList("select author_id from site_day_phone where id = ?", UUID.class, e.id());
        if (!before.isEmpty()) {
            if (!before.getFirst().equals(me.getId())) throw new BusinessRuleException("ENTRY_ID_USED", "Cet identifiant de saisie est déjà utilisé.");
            return false;
        }
        List<NewLine> people = e.team() == null ? List.of() : e.team().stream()
                .map(t -> new NewLine("PEOPLE", t.trade(), t.count(), t.hours(), null, null, null, t.contractId(), null)).toList();
        if (people.isEmpty()) throw new BadRequestException("TEAM_EMPTY", "Dites qui est présent aujourd'hui.");

        Instant captured = e.capturedAt() == null || e.capturedAt().isAfter(Instant.now()) ? Instant.now() : e.capturedAt();
        LocalDate day = captured.atZone(TUNIS).toLocalDate();
        SiteDayQuery.Sheet sheet = days.start(me, e.projectId(), day).today();
        UUID id = sheet == null ? e.id() : sheet.day().id();
        if (sheet != null && !sheet.day().canChange()) {
            throw new BusinessRuleException("DAY_EXISTS", "La fiche de ce jour est déjà écrite par " + sheet.day().authorName() + ". Voyez ensemble ce qui change.");
        }
        List<NewLine> lines = new ArrayList<>(people.stream().map(p -> withArticle(p, sheet)).toList());
        if (sheet != null) sheet.lines().stream().filter(l -> !"PEOPLE".equals(l.kind()) || l.idleReason() != null || l.lentId() != null)
                .map(l -> new NewLine(l.kind(), l.name(), l.quantity(), l.hours(), l.idleReason(), l.articleId(), l.fuel(), l.contractId(), l.lentId())).forEach(lines::add);
        String note = e.note() != null && !e.note().isBlank() ? e.note() : sheet == null ? null : sheet.day().note();
        service.save(auth, new SiteDayService.NewDay(id, e.projectId(), day, note, sheet == null ? null : sheet.day().version(), lines, List.of(), null, null, null, null), List.of());
        jdbc.update("""
                insert into site_day_phone (id, org_id, day_id, phone_id, author_id, people, captured_at, clock_gap_seconds, lat, lng, accuracy_m, position_mocked)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, e.id(), me.getOrgId(), id, from.phoneId(), me.getId(), people.stream().map(NewLine::quantity).reduce(BigDecimal.ZERO, BigDecimal::add),
                Timestamp.from(captured), from.clockGap(), from.lat(), from.lng(), from.accuracyM(), from.mocked());
        return true;
    }

    /** The article the office gave to this trade stays, when the sheet names one only. */
    private static NewLine withArticle(NewLine p, SiteDayQuery.Sheet sheet) {
        if (sheet == null || p.name() == null) return p;
        List<UUID> articles = sheet.lines().stream().filter(l -> "PEOPLE".equals(l.kind()) && l.idleReason() == null && l.name().equalsIgnoreCase(p.name().trim())
                && Objects.equals(l.contractId(), p.contractId())).map(SiteDayQuery.Line::articleId).toList();
        return articles.size() != 1 ? p : new NewLine(p.kind(), p.name(), p.quantity(), p.hours(), null, articles.getFirst(), null, p.contractId(), p.lentTo());
    }
}
