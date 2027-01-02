package tn.hydra.field;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.field.crew.CrewSheet;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.sql.Date;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * T59 (docs/modules/field/feuille-du-jour.md): writes the sheet of the day of a chantier. One sheet per day and chantier; a quantity said here becomes a
 * « Saisie de terrain » like any other, checked once by the office. Every change stays in « Historique ».
 */
@Service
public class SiteDayService {

    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    private static final int MAX_LINES = 40, MAX_WORKS = 10;

    /** kind + name: a new name is kept for the next days. articleId null = the whole chantier.
     *  fuel: litres put in a machine. contractId: people or machine of this subcontract, null = ours. lentTo: ours, working for this subcontract (FJ17). */
    public record NewLine(String kind, String name, BigDecimal quantity, BigDecimal hours, String idleReason, UUID articleId, BigDecimal fuel, UUID contractId, UUID lentTo) {}

    /** id: made by the sender, so sending again does not count twice. stretch: where on a line, null = not said (T360). */
    public record NewWork(UUID id, UUID articleId, BigDecimal quantity, String uom, WorkStretches.Stretch stretch) {
        @com.fasterxml.jackson.annotation.JsonCreator
        public NewWork {}

        public NewWork(UUID id, UUID articleId, BigDecimal quantity, String uom) { this(id, articleId, quantity, uom, null); }
    }

    /** version null = a new sheet. conditions null = not said by this sender, what is written stays.
     *  workers null = this sender does not know the names, those written stay (T216).
     *  fuelFrom null: this sender does not ask, what is written stays (T444).
     *  teamId null: the team this person leads, else the whole chantier; whole: the whole chantier, said by the person (T162). The team of a sheet never changes. */
    public record NewDay(UUID id, UUID projectId, LocalDate day, String note, Integer version, List<NewLine> lines, List<NewWork> works, List<UUID> conditions, UUID teamId, Boolean whole,
                         List<CrewSheet.NewWorker> workers, String fuelFrom) {
        @com.fasterxml.jackson.annotation.JsonCreator
        public NewDay {}

        public NewDay(UUID id, UUID projectId, LocalDate day, String note, Integer version, List<NewLine> lines, List<NewWork> works, List<UUID> conditions, UUID teamId, Boolean whole,
                      List<CrewSheet.NewWorker> workers) { this(id, projectId, day, note, version, lines, works, conditions, teamId, whole, workers, null); }
    }

    /** said: what the person gets back at once, in quantities (FJ7). */
    public record Saved(SiteDayQuery.Sheet sheet, List<String> said) {}

    private final JdbcTemplate jdbc;
    private final SiteEntryQuery entries;
    private final SiteEntryService works;
    private final SiteDayQuery query;
    private final EventLogService audit;
    private final SiteConditionService conditions;
    private final SiteTeams teams;
    private final SiteResourceService resources;
    private final CrewSheet crew;
    private final WorkStretches stretches;
    private final SheetFuel fuel;

    public SiteDayService(JdbcTemplate jdbc, SiteEntryQuery entries, SiteEntryService works, SiteDayQuery query, EventLogService audit,
                          SiteConditionService conditions, SiteTeams teams, SiteResourceService resources, CrewSheet crew, WorkStretches stretches, SheetFuel fuel) {
        this.fuel = fuel;
        this.stretches = stretches;
        this.crew = crew;
        this.teams = teams;
        this.resources = resources;
        this.conditions = conditions;
        this.jdbc = jdbc;
        this.entries = entries;
        this.works = works;
        this.query = query;
        this.audit = audit;
    }

    @Transactional
    public Saved save(Authentication auth, NewDay d, List<MultipartFile> photos) {
        AppUser me = entries.me(auth);
        if (d == null || d.id() == null || d.projectId() == null) throw new BadRequestException("PROJECT_REQUIRED", "Choisissez un chantier.");
        LocalDate today = LocalDate.now(TUNIS);
        if (d.day() == null || d.day().isAfter(today) || d.day().getYear() < 2000) {
            throw new BadRequestException("DAY_INVALID", "Indiquez un jour passé, ou aujourd'hui.");
        }
        List<NewLine> lines = d.lines() == null ? List.of() : d.lines();
        List<NewWork> done = d.works() == null ? List.of() : d.works();
        List<MultipartFile> files = photos == null ? List.of() : photos;
        String note = SiteEntryService.blank(d.note());
        boolean named = d.workers() != null && !d.workers().isEmpty();
        if (lines.isEmpty() && done.isEmpty() && files.isEmpty() && note == null && !named) {
            throw new BadRequestException("DAY_EMPTY", "Ajoutez au moins une équipe, un engin, une quantité ou une note.");
        }
        if (lines.size() > MAX_LINES || done.size() > MAX_WORKS) throw new BadRequestException("DAY_TOO_LONG", "La fiche a trop de lignes (40 au plus).");
        if (note != null && note.length() > 1000) throw new BadRequestException("NOTE_TOO_LONG", "La note a 1 000 caractères au plus.");
        entries.requireCarrier(me, d.projectId());
        if (d.workers() == null && d.version() != null && crew.hasNames(me.getOrgId(), d.id())) lines = lines.stream().filter(l -> !oursAtWork(l)).toList();   // an older phone sends them back: the names make them
        checkArticles(me, d, lines, done);
        checkContracts(me, d.projectId(), lines);

        if (d.version() == null) create(me, d, note);
        else change(me, d, note);
        writeLines(me, d.id(), lines);
        crew.write(me, d.id(), d.workers());
        conditions.write(me, d.id(), d.conditions());

        List<String> said = new ArrayList<>();
        String toGive = fuel.write(me, d.id(), d.fuelFrom());
        Instant when = d.day().equals(today) ? Instant.now() : d.day().atTime(LocalTime.of(17, 0)).atZone(TUNIS).toInstant();
        boolean first = true;
        for (NewWork w : done) {
            if (w.id() == null || w.quantity() == null) throw new BadRequestException("QUANTITY_REQUIRED", "Indiquez la quantité faite.");
            works.create(auth, new SiteEntryService.NewEntry(w.id(), d.projectId(), "WORK", when, null, note, null, null, w.quantity(), w.uom(), null, null, w.articleId()),
                    first ? files : List.of());
            first = false;
            said.add(said(me, d.projectId(), w));
            if (w.stretch() == null) continue;
            stretches.keep(me, d.projectId(), w.id(), w.stretch());
            String twice = stretches.said(me.getOrgId(), w.id(), w.articleId() == null ? null : w.articleId().toString());
            if (twice != null) said.add(twice);
        }
        if (first && !files.isEmpty()) {
            works.create(auth, new SiteEntryService.NewEntry(UUID.nameUUIDFromBytes(("photos:" + d.id() + ":" + d.version()).getBytes()), d.projectId(), "WORK", when, null,
                    note == null ? "Photos de la fiche du jour" : note, null, null, null, null, null, null, null), files);
        }
        if (toGive != null) said.add(toGive);
        return new Saved(query.sheet(me, d.id()), said);
    }

    /** PT-12: our people who worked for us; a loan, a stop and a subcontractor are never made by a name. */
    private static boolean oursAtWork(NewLine l) {
        return "PEOPLE".equals(l.kind()) && l.contractId() == null && l.lentTo() == null && l.idleReason() == null;
    }

    private void create(AppUser me, NewDay d, String note) {
        SiteTeams.Crew crew = teams.of(me, d.projectId(), d.teamId(), Boolean.TRUE.equals(d.whole()));
        try {
            int added = jdbc.update("""
                    insert into site_day (id, org_id, project_id, day, note, created_by, team_id) values (?, ?, ?, ?, ?, ?, ?) on conflict (id) do nothing
                    """, d.id(), me.getOrgId(), d.projectId(), Date.valueOf(d.day()), note, me.getId(), crew == null ? null : crew.id());
            if (added == 0) sentAgain(me, d);
            else audit.log("SITE_DAY_CREATED", "site_day", d.id(), "{}");
        } catch (DuplicateKeyException e) {
            throw new BusinessRuleException("DAY_EXISTS", crew == null ? "Une fiche existe déjà pour ce chantier et ce jour : ouvrez-la pour la compléter."
                    : "La fiche de l'équipe « " + crew.name() + " » existe déjà pour ce jour : ouvrez-la pour la compléter.");
        }
    }

    /** The answer of the first sending was lost (weak network): the same sheet again, nothing twice. */
    private void sentAgain(AppUser me, NewDay d) {
        boolean same = !jdbc.queryForList("select 1 from site_day where id = ? and org_id = ? and project_id = ? and day = ? and created_by = ? and version = 0",
                d.id(), me.getOrgId(), d.projectId(), Date.valueOf(d.day()), me.getId()).isEmpty();
        if (!same) throw new BusinessRuleException("DAY_CHANGED", "Cette fiche a changé depuis. Rouvrez-la, puis recommencez.");
        jdbc.update("delete from site_day_line where day_id = ? and org_id = ?", d.id(), me.getOrgId());
    }

    private void change(AppUser me, NewDay d, String note) {
        if (!query.sheet(me, d.id()).day().canChange()) throw new AccessDeniedException("Sheet not changeable by this person");
        int done = jdbc.update("""
                update site_day set note = ?, version = version + 1, updated_by = ?, updated_at = now()
                 where id = ? and org_id = ? and project_id = ? and day = ? and version = ?
                """, note, me.getId(), d.id(), me.getOrgId(), d.projectId(), Date.valueOf(d.day()), d.version());
        if (done == 0) throw new BusinessRuleException("DAY_CHANGED", "Une autre personne vient de changer cette fiche. Rouvrez-la, puis recommencez.");
        jdbc.update("delete from site_day_line where day_id = ? and org_id = ?", d.id(), me.getOrgId());
        audit.log("SITE_DAY_CHANGED", "site_day", d.id(), "{}");
    }

    private void writeLines(AppUser me, UUID day, List<NewLine> lines) {
        int position = 1;
        for (NewLine l : lines) {
            String name = SiteEntryService.blank(l.name());
            if (l.kind() == null || !Set.of("PEOPLE", "MACHINE").contains(l.kind()) || name == null || name.length() < 2 || name.length() > 60) {
                throw new BadRequestException("LINE_NAME", "Donnez le métier ou l'engin de chaque ligne (2 à 60 lettres).");
            }
            if (l.quantity() == null || l.quantity().signum() <= 0 || l.quantity().compareTo(BigDecimal.valueOf(500)) > 0) {
                throw new BadRequestException("LINE_QUANTITY", "« " + name + " » : indiquez combien ils étaient (1 à 500).");
            }
            if (l.hours() == null || l.hours().signum() < 0 || l.hours().compareTo(BigDecimal.valueOf(24)) > 0) {
                throw new BadRequestException("LINE_HOURS", "« " + name + " » : indiquez les heures de chacun (0 à 24).");
            }
            if (l.idleReason() != null && !SiteDayQuery.IDLE.containsKey(l.idleReason())) throw new BadRequestException("LINE_IDLE", "Raison d'arrêt inconnue.");
            if (l.hours().signum() == 0 && l.idleReason() == null) throw new BadRequestException("LINE_IDLE", "« " + name + " » n'a pas travaillé : dites pourquoi.");
            if (l.fuel() != null && (!"MACHINE".equals(l.kind()) || l.fuel().signum() <= 0 || l.fuel().compareTo(BigDecimal.valueOf(5000)) > 0)) {
                throw new BadRequestException("LINE_FUEL", "« " + name + " » : le gasoil se dit en litres, pour un engin (5 000 au plus).");
            }
            jdbc.update("""
                    insert into site_day_line (org_id, day_id, position, resource_id, quantity, hours, idle_reason, article_id, fuel_litres, contract_id, lent_contract_id)
                    values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    """, me.getOrgId(), day, position++, resources.named(me, l.kind(), name), l.quantity(), l.hours(), l.idleReason(), l.articleId(), l.fuel(), l.contractId(), l.lentTo());
        }
    }

    private void checkArticles(AppUser me, NewDay d, List<NewLine> lines, List<NewWork> done) {
        Set<UUID> kept = new HashSet<>();
        if (d.version() != null) {                        // an article stopped since stays on the sheet that already names it
            kept.addAll(jdbc.queryForList("select article_id from site_day_line where org_id = ? and day_id = ? and article_id is not null", UUID.class, me.getOrgId(), d.id()));
        }
        Set<UUID> asked = new HashSet<>();
        lines.forEach(l -> { if (l.articleId() != null && !kept.contains(l.articleId())) asked.add(l.articleId()); });
        if (d.workers() != null) d.workers().forEach(w -> { if (w.articleId() != null && !kept.contains(w.articleId())) asked.add(w.articleId()); });
        done.forEach(w -> { if (w.articleId() != null) asked.add(w.articleId()); });
        asked.forEach(a -> entries.requireArticle(me, d.projectId(), a));
    }

    private void checkContracts(AppUser me, UUID project, List<NewLine> lines) {
        if (lines.stream().anyMatch(l -> l.contractId() != null && l.lentTo() != null)) {
            throw new BadRequestException("LINE_LENT", "Une ligne est au sous-traitant, ou à nous et prêtée : pas les deux.");
        }
        UUID[] asked = lines.stream().flatMap(l -> java.util.stream.Stream.of(l.contractId(), l.lentTo())).filter(java.util.Objects::nonNull).distinct().toArray(UUID[]::new);
        if (asked.length == 0) return;
        int known = jdbc.queryForObject("select count(*) from sub_contract where org_id = ? and project_id = ? and id = any (?)", Integer.class, me.getOrgId(), project, asked);
        if (known != asked.length) throw new BadRequestException("CONTRACT_UNKNOWN", "Ce sous-traitant n'a pas de contrat sur ce chantier.");
    }

    /** « 120 m envoyés à vérifier. Déjà acceptés : 300 sur 400 m. » Quantities, never an amount. */
    private String said(AppUser me, UUID project, NewWork w) {
        Map<String, Object> a = w.articleId() == null ? Map.of() : jdbc.queryForMap("""
                select min(b.article_label) as label, coalesce(min(b.unit), '') as unit, sum(b.quantity) as market,
                       coalesce((select sum(x.done_quantity) from site_work_done x where x.org_id = ? and x.project_id = ? and x.article_key = ?), 0) as done
                  from bordereau_article b where b.org_id = ? and b.project_id = ? and b.article_key = ?
                """, me.getOrgId(), project, w.articleId().toString(), me.getOrgId(), project, w.articleId().toString());
        if (a.isEmpty()) return number(w.quantity()) + " " + (w.uom() == null ? "" : w.uom()) + " envoyés à vérifier.";
        return a.get("label") + " : " + number(w.quantity()) + " " + a.get("unit") + " envoyés à vérifier. Déjà acceptés : " + number((BigDecimal) a.get("done"))
                + (a.get("market") == null ? "" : " sur " + number((BigDecimal) a.get("market"))) + " " + a.get("unit") + ".";
    }

    static String number(BigDecimal v) {
        return new java.text.DecimalFormat("#,##0.###", java.text.DecimalFormatSymbols.getInstance(java.util.Locale.FRANCE)).format(v)
                .replace('\u202f', ' ').replace('\u00a0', ' ');
    }
}
