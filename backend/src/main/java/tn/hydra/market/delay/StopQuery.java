package tn.hydra.market.delay;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.common.PageResponse;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** T94 (DA7 to DA9): the stops of the chantiers a person sees. It shows no amount, so the site may read it. */
@Service
public class StopQuery {

    /** The right of the site; who reads the market also reads its stops. */
    public static final String DECLARE = "STOP_DECLARE";

    public record StopFile(UUID id, String kind, String name, boolean image) {}

    /** days: up to today when the site is still stopped. due: see {@link StopRules.Read}. answer: the paper that accepted it. canWrite: this person may follow the request. marketId: only for that person, null when the chantier has no market. overlap: another stop of the same chantier on the same days, in words; it is said, never refused. */
    public record Row(UUID id, UUID projectId, String projectName, UUID causeId, String cause, boolean weather, boolean byClient, LocalDate startedOn, LocalDate endedOn, long days, String place, String note,
                      BigDecimal rainMm, BigDecimal windKmh, LocalDate requestedOn, String requestRef, LocalDate refusedOn, String refuseNote, StopRules.State state, boolean open, LocalDate due,
                      boolean late, String proof, boolean askedLate, String answer, List<StopFile> files, String by, int version, boolean canDeclare, boolean canWrite, UUID marketId, String overlap) {}

    public record Filter(List<String> project, List<String> state, List<String> cause, String q) {}

    public record Choice(UUID id, String label) {}

    private final JdbcTemplate jdbc;
    private final DelaySettings settings;
    private final PaperFiles files;

    public StopQuery(JdbcTemplate jdbc, DelaySettings settings, PaperFiles files) {
        this.jdbc = jdbc;
        this.settings = settings;
        this.files = files;
    }

    @Transactional(readOnly = true)
    public PageResponse<Row> page(AppUser me, Filter f, int page, int size) {
        List<Row> all = filtered(me, f);
        int s = Math.clamp(size, 1, 200), from = Math.min(Math.max(page, 0) * s, all.size());
        return new PageResponse<>(all.subList(from, Math.min(from + s, all.size())), all.size(), Math.max(page, 0), s);
    }

    @Transactional(readOnly = true)
    public byte[] export(AppUser me, Filter f) {
        List<Row> rows = filtered(me, f);
        List<Object[]> out = new ArrayList<>(rows.stream().map(r -> new Object[] {r.projectName(), r.cause(), r.startedOn(), r.endedOn(), r.days(), Words.stop(r.state()), r.requestedOn(), r.requestRef(),
                r.due(), r.answer() != null ? r.answer() : r.refuseNote(), r.rainMm(), r.windKmh(), (long) r.files().size(), r.proof(), r.note()}).toList());
        out.add(new Object[] {"Total", null, null, null, rows.stream().mapToLong(Row::days).sum()});
        return ExcelTable.write("Arrêts de chantier", new String[] {"Chantier", "Cause", "Premier jour", "Dernier jour", "Jours", "État", "Demandé le", "N° de la demande", "À faire avant le", "Réponse",
                "Pluie (mm)", "Vent (km/h)", "Fichiers", "Ce qui manque", "Note"}, out);
    }

    private List<Row> filtered(AppUser me, Filter f) {
        List<String> words = f.q() == null ? List.of() : List.of(plain(f.q()).split("\\s+")).stream().filter(w -> !w.isEmpty()).toList();
        return read(me, null, null).stream().filter(r -> in(f.project(), r.projectName())).filter(r -> in(f.cause(), r.cause()))
                .filter(r -> in(f.state(), r.state().name()) || (f.state() != null && f.state().contains("OPEN") && r.open()))
                .filter(r -> words.stream().allMatch(w -> plain(r.projectName() + " " + r.cause() + " " + r.place() + " " + r.note() + " " + r.requestRef()).contains(w))).toList();
    }

    private static boolean in(List<String> asked, String value) {
        List<String> given = asked == null ? List.of() : asked.stream().filter(v -> v != null && !v.isBlank()).toList();
        return given.isEmpty() || given.contains(value);
    }

    private static String plain(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    /** The stops of one chantier, for its market. The caller has checked the right on the market. */
    List<Row> ofProject(AppUser me, UUID projectId) {
        return read(me, projectId, null);
    }

    /** One stop this person sees, else 404. */
    @Transactional(readOnly = true)
    public Row one(AppUser me, UUID id) {
        return read(me, null, id).stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("STOP_NOT_FOUND", "Arrêt introuvable."));
    }

    /** The chantiers where this person may say that the work stopped. */
    @Transactional(readOnly = true)
    public List<Choice> projects(AppUser me) {
        return jdbc.query("select p.id, p.name from project p where p.org_id = ? and p.kind = 'CHANTIER' and p.status = 'ACTIF' and (? or hydra_sees_project(p.id, ?, ?)) order by p.name",
                (rs, n) -> new Choice(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId(), owner(me), me.getId(), DECLARE);
    }

    @Transactional(readOnly = true)
    public DownloadFile file(AppUser me, UUID stopId, UUID fileId) {
        one(me, stopId);
        List<UUID> doc = jdbc.queryForList("select document_id from mkt_stop_file where id = ? and stop_id = ? and org_id = ? and removed_at is null", UUID.class, fileId, stopId, me.getOrgId());
        return files.open(me.getOrgId(), doc.stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("FILE_NOT_FOUND", "Fichier introuvable.")));
    }

    private List<Row> read(AppUser me, UUID projectId, UUID id) { return read(me, projectId, id, true); }

    /** together: also the other stops of the same days. Each stop then reads all those of its chantier, so « Accueil », which does not show them, does not ask (T431). */
    private static final String TOGETHER = """
                       (select string_agg(c2.label || ', du ' || to_char(s2.started_on, 'DD/MM/YYYY') || coalesce(' au ' || to_char(s2.ended_on, 'DD/MM/YYYY'), ', encore arrêté'), ' ; ' order by s2.started_on)
                          from mkt_stop s2 join mkt_stop_cause c2 on c2.id = s2.cause_id where s2.org_id = s.org_id and s2.project_id = s.project_id and s2.id <> s.id and s2.cancelled_at is null
                           and s2.started_on <= coalesce(s.ended_on, 'infinity') and s.started_on <= coalesce(s2.ended_on, 'infinity'))""";

    private List<Row> read(AppUser me, UUID projectId, UUID id, boolean together) {
        DelaySettings.Settings s = settings.of(me.getOrgId());
        LocalDate today = Words.today();
        Map<UUID, List<StopFile>> papers = new HashMap<>();
        jdbc.query("""
                select f.stop_id, f.id, f.kind, d.title, coalesce(r.mime_type, '') from mkt_stop_file f join document d on d.id = f.document_id
                  join mkt_stop s on s.id = f.stop_id left join document_revision r on r.document_id = d.id
                 where f.org_id = ? and f.removed_at is null and (?::uuid is null or s.project_id = ?) and (?::uuid is null or s.id = ?) order by f.created_at
                """, rs -> { papers.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(new StopFile(rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4),
                rs.getString(5).startsWith("image/"))); }, me.getOrgId(), projectId, projectId, id, id);
        return jdbc.query("""
                select s.id, s.project_id, p.name, s.cause_id, c.label, c.weather, c.by_client, c.claimable, s.started_on, s.ended_on, s.place, s.note, s.rain_mm, s.wind_kmh,
                       s.requested_on, s.request_ref, s.refused_on, s.refuse_note, coalesce(u.full_name, u.email), s.version, k.request_days, k.answer_days,
                       (select string_agg(case o.paper when 'AVENANT' then 'Avenant' else 'OS' end || coalesce(' n°' || o.number, '') || ' du ' || to_char(o.dated_on, 'DD/MM/YYYY'), ', ' order by o.dated_on)
                          from mkt_service_order o where o.stop_id = s.id and o.cancelled_at is null),
                       p.may_declare, p.may_write, m.id,
                       %s
                  from mkt_stop s
                  -- T187: the rights are the ones of the chantier: asked once per chantier, never once per line
                  join (with once as materialized (select r.id, r.name, ? or hydra_sees_project(r.id, ?, 'STOP_DECLARE') or hydra_sees_project(r.id, ?, 'MARKET_READ') as may_read,
                               ? or (hydra_has_permission(?, 'STOP_DECLARE') and hydra_sees_project(r.id, ?, 'STOP_DECLARE')) as may_declare,
                               ? or (hydra_has_permission(?, 'MARKET_WRITE') and hydra_sees_project(r.id, ?, 'MARKET_WRITE')) as may_write
                          from project r where r.org_id = ?) select * from once) p on p.id = s.project_id
                  join mkt_stop_cause c on c.id = s.cause_id left join app_user u on u.id = s.created_by
                  left join mkt_market m on m.project_id = s.project_id and m.archived_at is null left join mkt_contract_card k on k.market_id = m.id
                 where s.org_id = ? and s.cancelled_at is null and p.may_read %s %s
                 order by (s.ended_on is null) desc, s.started_on desc, s.created_at desc
                """.formatted(together ? TOGETHER : "null::text", projectId == null ? "" : "and s.project_id = '" + projectId + "'", id == null ? "" : "and s.id = '" + id + "'"), (rs, n) -> {
            UUID stop = rs.getObject(1, UUID.class);
            List<StopFile> mine = papers.getOrDefault(stop, List.of());
            LocalDate first = rs.getObject(9, LocalDate.class), last = rs.getObject(10, LocalDate.class), asked = rs.getObject(15, LocalDate.class), refused = rs.getObject(17, LocalDate.class);
            int requestDays = rs.getObject(21) == null ? s.requestDays() : rs.getInt(21), answerDays = rs.getObject(22) == null ? s.answerDays() : rs.getInt(22);
            String answer = rs.getString(23);
            BigDecimal rain = rs.getBigDecimal(13), wind = rs.getBigDecimal(14);
            StopRules.Read r = StopRules.read(new StopRules.Facts(rs.getBoolean(8), rs.getBoolean(6), first, last, asked, refused, answer != null, count(mine, "PROOF"), count(mine, "REQUEST"), rain, wind),
                    requestDays, answerDays, today);
            LocalDate until = last != null ? last : today;
            return new Row(stop, rs.getObject(2, UUID.class), rs.getString(3), rs.getObject(4, UUID.class), rs.getString(5), rs.getBoolean(6), rs.getBoolean(7), first, last,
                    Math.max(0, ChronoUnit.DAYS.between(first, until) + 1), rs.getString(11), rs.getString(12), rain, wind, asked, rs.getString(16), refused, rs.getString(18), r.state(), r.open(), r.due(),
                    r.late(), r.proof(), StopRules.askedLate(first, asked, requestDays), answer, mine, rs.getString(19), rs.getInt(20), rs.getBoolean(24), rs.getBoolean(25), rs.getBoolean(25) ? rs.getObject(26, UUID.class) : null, rs.getString(27));
        }, owner(me), me.getId(), me.getId(), owner(me), me.getId(), me.getId(), owner(me), me.getId(), me.getId(), me.getOrgId(), me.getOrgId());
    }

    private static int count(List<StopFile> files, String kind) {
        return (int) files.stream().filter(f -> f.kind().equals(kind)).count();
    }

    static boolean owner(AppUser me) {
        return Boolean.TRUE.equals(me.getIsOwner());
    }

    /** T94, « À faire »: the stops this person follows and that ask for something: to request, no answer in time, or a proof that is missing. */
    public List<Row> toDo(AppUser me) {
        return read(me, null, null, false).stream().filter(Row::canWrite)
                .filter(r -> r.state() == StopRules.State.TO_REQUEST || (r.state() == StopRules.State.WAITING && (r.late() || r.proof() != null))).toList();
    }

}
