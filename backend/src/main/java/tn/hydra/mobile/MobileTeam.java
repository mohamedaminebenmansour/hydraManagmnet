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
import tn.hydra.history.ChangeContext;
import tn.hydra.mobile.MobileEntry.Entry;
import tn.hydra.subaccess.ProposalQuery;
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
 * people and, since T355, the machines it touched: the rest of the sheet, note, quantities and names stay (PT-12); its count stays in site_day_phone.
 */
@Service
public class MobileTeam {

    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    private final JdbcTemplate jdbc;
    private final ChangeContext context;
    private final SiteEntryQuery entries;
    private final SiteDayQuery days;
    private final SiteDayService service;

    public MobileTeam(JdbcTemplate jdbc, SiteEntryQuery entries, SiteDayQuery days, SiteDayService service, ChangeContext context) {
        this.context = context;
        this.jdbc = jdbc;
        this.entries = entries;
        this.days = days;
        this.service = service;
    }

    /** False: this person sent it before. */
    @Transactional
    public boolean receive(Authentication auth, Entry e, FromPhone from) {
        AppUser me = entries.me(auth);
        context.notedAt(e.capturedAt());
        if (e.projectId() == null) throw new BadRequestException("PROJECT_REQUIRED", "Choisissez un chantier.");
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "site_day:" + e.projectId());
        List<UUID> before = jdbc.queryForList("select author_id from site_day_phone where id = ?", UUID.class, e.id());
        if (!before.isEmpty()) {
            if (!before.getFirst().equals(me.getId())) throw new BusinessRuleException("ENTRY_ID_USED", "Cet identifiant de saisie est déjà utilisé.");
            return false;
        }
        List<NewLine> people = e.team() == null ? List.of() : e.team().stream()
                .map(t -> new NewLine("PEOPLE", t.trade(), t.count(), t.hours(), null, null, null, t.contractId(), null)).toList();
        List<NewLine> machines = e.machines() == null ? List.of() : e.machines().stream()
                .map(m -> new NewLine("MACHINE", m.name(), m.count() == null ? BigDecimal.ONE : m.count(), m.idle() == null ? m.hours() : BigDecimal.ZERO, m.idle(), null, null, m.contractId(), null)).toList();
        if (people.isEmpty() && machines.isEmpty()) throw new BadRequestException("TEAM_EMPTY", "Dites qui est présent aujourd'hui.");

        Instant captured = e.capturedAt() == null || e.capturedAt().isAfter(Instant.now()) ? Instant.now() : e.capturedAt();
        LocalDate day = captured.atZone(TUNIS).toLocalDate();
        SiteDayQuery.Sheet sheet = days.start(me, e.projectId(), day).today();
        UUID id = sheet == null ? e.id() : sheet.day().id();
        if (sheet != null && !sheet.day().canChange()) throw written(sheet);
        List<NewLine> lines = new ArrayList<>(people.stream().map(p -> withArticle(p, sheet)).toList());
        machines.stream().filter(m -> !lent(m, sheet)).map(m -> withArticle(m, sheet)).forEach(lines::add);
        if (sheet != null) sheet.lines().stream().filter(l -> stays(l, !people.isEmpty(), machines)).map(MobileTeam::asWritten).forEach(lines::add);
        String note = e.note() != null && !e.note().isBlank() ? e.note() : sheet == null ? null : sheet.day().note();
        service.save(auth, new SiteDayService.NewDay(id, e.projectId(), day, note, sheet == null ? null : sheet.day().version(), lines, List.of(), null, null, null, null), List.of());
        jdbc.update("""
                insert into site_day_phone (id, org_id, day_id, phone_id, author_id, people, captured_at, clock_gap_seconds, lat, lng, accuracy_m, position_mocked)
                values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, e.id(), me.getOrgId(), id, from.phoneId(), me.getId(), people.stream().map(NewLine::quantity).reduce(BigDecimal.ZERO, BigDecimal::add),
                Timestamp.from(captured), from.clockGap(), from.lat(), from.lng(), from.accuracyM(), from.mocked());
        return true;
    }

    /** T384 (CS16): what a subcontractor proposed joins the sheet of its day. His people are replaced, everybody else and every other machine stays as written. */
    void confirm(Authentication auth, ProposalQuery.Proposal p) {
        AppUser me = entries.me(auth);
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "site_day:" + p.projectId());
        SiteDayQuery.Sheet sheet = days.start(me, p.projectId(), p.day()).today();
        if (sheet != null && !sheet.day().canChange()) throw written(sheet);
        List<NewLine> his = p.lines().stream().map(l -> withArticle(new NewLine(l.kind(), l.name(), l.count(), l.hours(), l.idle(), null, null, p.contractId(), null), sheet)).toList();
        boolean people = !p.people().isEmpty();
        List<NewLine> lines = new ArrayList<>();
        if (sheet != null) sheet.lines().stream().filter(l -> l.lentId() != null || !p.contractId().equals(l.contractId()) || ("PEOPLE".equals(l.kind()) ? !people || l.idleReason() != null : his.stream().noneMatch(m -> same(l, m))))
                .map(MobileTeam::asWritten).forEach(lines::add);
        lines.addAll(his);
        service.save(auth, new SiteDayService.NewDay(sheet == null ? UUID.randomUUID() : sheet.day().id(), p.projectId(), p.day(), sheet == null ? null : sheet.day().note(), sheet == null ? null : sheet.day().version(), lines, List.of(), null, null, null, null), List.of());
    }

    private static BusinessRuleException written(SiteDayQuery.Sheet sheet) { return new BusinessRuleException("DAY_EXISTS", "La fiche de ce jour est déjà écrite par " + sheet.day().authorName() + ". Voyez ensemble ce qui change."); }

    private static NewLine asWritten(SiteDayQuery.Line l) { return new NewLine(l.kind(), l.name(), l.quantity(), l.hours(), l.idleReason(), l.articleId(), l.fuel(), l.contractId(), l.lentId()); }

    /** What the phone did not say stays: a loan, people who waited, a machine that nobody touched, everybody when only machines were said. */
    private static boolean stays(SiteDayQuery.Line l, boolean peopleSaid, List<NewLine> machines) {
        if (l.lentId() != null) return true;
        if ("PEOPLE".equals(l.kind())) return !peopleSaid || l.idleReason() != null;
        return machines.stream().noneMatch(m -> same(l, m));
    }

    /** SC7: our machine is already written as lent on this sheet; it is not counted twice. */
    private static boolean lent(NewLine m, SiteDayQuery.Sheet sheet) {
        return sheet != null && m.contractId() == null && sheet.lines().stream().anyMatch(l -> l.lentId() != null && l.kind().equals(m.kind()) && l.name().equalsIgnoreCase(name(m)));
    }

    private static boolean same(SiteDayQuery.Line l, NewLine n) { return l.kind().equals(n.kind()) && l.name().equalsIgnoreCase(name(n)) && Objects.equals(l.contractId(), n.contractId()); }

    private static String name(NewLine n) { return n.name() == null ? "" : n.name().trim(); }

    /** The article and the fuel that the office gave to this trade or this machine stay, when the sheet has one line of it only. */
    private static NewLine withArticle(NewLine p, SiteDayQuery.Sheet sheet) {
        if (sheet == null) return p;
        List<SiteDayQuery.Line> old = sheet.lines().stream().filter(l -> l.lentId() == null && same(l, p) && (l.idleReason() == null || "MACHINE".equals(l.kind()))).toList();
        return old.size() != 1 ? p : new NewLine(p.kind(), p.name(), p.quantity(), p.hours(), p.idleReason(), old.getFirst().articleId(), old.getFirst().fuel(), p.contractId(), p.lentTo());
    }
}
