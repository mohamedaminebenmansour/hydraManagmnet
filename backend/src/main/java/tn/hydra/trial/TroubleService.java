package tn.hydra.trial;

import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.answer.AnswerVoice;
import tn.hydra.answer.Refusal;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.io.IOException;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** T189 (docs/modules/trial/spec.md TR6 to TR9) « Un souci ? »: what a person says of HYDRA itself, with the page and the versions. Never an amount or a name taken from the screen. */
@Service
public class TroubleService {

    public record NewTrouble(UUID id, String page, String pageName, Integer width, String front, String words, byte[] voice) {}

    public record Row(UUID id, String page, String pageName, Integer width, String front, String server, String words, boolean voice, boolean voiceErased, String by, OffsetDateTime at, String kind, String answer, OffsetDateTime doneAt) {}

    public record Page(List<Row> items, long total, int page, int size, long open) {}

    public record Decision(String kind, String answer, Boolean done) {}

    public record Support(int count, String text) {}

    public record Todo(long count, LocalDate oldest) {}

    private static final int A_DAY = 30, SIZE = 20;
    private static final List<String> KINDS = List.of("STOPS", "WRONG", "SLOW", "UNCLEAR", "IDEA");
    private static final List<String> KIND_WORDS = List.of("Arrête le travail", "Montant faux", "Lent", "Pas clair", "Idée");
    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    private static final DateTimeFormatter AT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    /** The most serious first, then the oldest: what stops the work is read before what is ugly. */
    private static final String FIRST = " order by array_position(array['STOPS', 'WRONG', 'SLOW', 'UNCLEAR', 'IDEA'], t.kind) nulls first, t.created_at";
    private static final String ROW = """
            select t.id, t.page, t.page_name, t.width, t.front, t.server, t.words, t.voice and v.erased_at is null as voice, v.erased_at is not null as voice_erased, coalesce(u.full_name, u.email) as by_name, t.created_at, t.kind, t.answer, t.done_at
              from trouble t join app_user u on u.id = t.created_by left join answer_voice v on v.id = t.id where t.org_id = ?""";

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final AnswerVoice voices;
    private final EventLogService audit;
    private final String version;

    public TroubleService(JdbcTemplate jdbc, AppUserRepository users, AnswerVoice voices, EventLogService audit) throws IOException {
        this.jdbc = jdbc;
        this.users = users;
        this.voices = voices;
        this.audit = audit;
        this.version = "V" + Arrays.stream(new PathMatchingResourcePatternResolver().getResources("classpath*:db/migration/V*.sql")).map(Resource::getFilename)
                .mapToInt(f -> Integer.parseInt(f.substring(1, f.indexOf("__")).split("[._]")[0])).max().orElse(0);
    }

    @Transactional
    public void add(Authentication auth, NewTrouble t) {
        AppUser me = me(auth);
        String words = blank(t.words());
        boolean voice = t.voice() != null && t.voice().length > 0;
        if (t.id() == null || words == null && !voice) throw new BadRequestException("TROUBLE_EMPTY", "Dites ce qui ne va pas : un mot, ou votre voix.");
        if (words != null && words.length() > 1000) throw new BadRequestException("TROUBLE_LONG", "1 000 lettres au plus. Dites le reste avec la voix.");
        // Two presses, or two phones: the first one is kept.
        jdbc.queryForList("select pg_advisory_xact_lock(hashtext(?))", "trouble" + me.getId());
        List<UUID> known = jdbc.queryForList("select created_by from trouble where id = ?", UUID.class, t.id());
        if (known.contains(me.getId())) return;
        if (!known.isEmpty()) throw new BusinessRuleException("TROUBLE_KNOWN", "Ce souci est déjà envoyé. Fermez, puis recommencez.");
        Integer today = jdbc.queryForObject("select count(*) from trouble where created_by = ? and created_at > now() - interval '1 day'", Integer.class, me.getId());
        if (today != null && today >= A_DAY) throw new BusinessRuleException("TROUBLE_MANY", A_DAY + " soucis envoyés depuis hier : appelez le gérant.");
        jdbc.update("insert into trouble (id, org_id, page, page_name, width, front, server, words, voice, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                t.id(), me.getOrgId(), address(t.page()), cut(t.pageName(), 80), t.width() == null || t.width() < 1 || t.width() > 20000 ? null : t.width(), cut(t.front(), 40), version, words, voice, me.getId());
        if (voice) voices.keep(me, t.id(), new Refusal(null, null, t.voice()));
    }

    /** TR7: « /sous-traitants/3f2b…?onglet=contrat » is « /sous-traitants/… »: no number, no filter, no name typed in a search. */
    static String address(String raw) {
        String path = raw == null ? "" : raw.split("[?#]", 2)[0].trim();
        List<String> parts = new ArrayList<>();
        for (String p : path.split("/")) if (!p.isEmpty()) parts.add(p.matches("[a-z-]{1,40}") ? p : "…");
        String page = "/" + String.join("/", parts);
        return page.length() > 200 ? page.substring(0, 200) : page;
    }

    @Transactional(readOnly = true)
    public List<Row> mine(Authentication auth) {
        AppUser me = me(auth);
        return jdbc.query(ROW + " and t.created_by = ? order by t.created_at desc limit 3", TroubleService::row, me.getOrgId(), me.getId());
    }

    @Transactional(readOnly = true)
    public Page list(Authentication auth, String state, int page) {
        AppUser me = gerant(auth);
        String where = "DONE".equals(state) ? " and t.done_at is not null" : " and t.done_at is null";
        int at = Math.max(0, Math.min(page, 10_000));
        long total = count("select count(*) from trouble t where t.org_id = ?" + where, me.getOrgId());
        List<Row> rows = jdbc.query(ROW + where + ("DONE".equals(state) ? " order by t.done_at desc" : FIRST) + ", t.id limit " + SIZE + " offset ?", TroubleService::row, me.getOrgId(), at * SIZE);
        return new Page(rows, total, at, SIZE, count("select count(*) from trouble t where t.org_id = ? and t.done_at is null", me.getOrgId()));
    }

    @Transactional(readOnly = true)
    public AnswerVoice.Sound voice(Authentication auth, UUID id) {
        AppUser me = me(auth);
        if (count("select count(*) from trouble t where t.id = ? and t.org_id = ? and (? or t.created_by = ?)", id, me.getOrgId(), owner(me), me.getId()) == 0) throw missing();
        return voices.read(me.getOrgId(), id);
    }

    @Transactional
    public void decide(Authentication auth, UUID id, Decision d) {
        AppUser me = gerant(auth);
        String answer = blank(d.answer());
        if (d.kind() != null && !KINDS.contains(d.kind())) throw new BadRequestException("TROUBLE_KIND", "Choisissez dans la liste.");
        if (answer != null && answer.length() > 500) throw new BadRequestException("TROUBLE_ANSWER", "500 lettres au plus.");
        boolean done = Boolean.TRUE.equals(d.done());
        int n = jdbc.update("""
                update trouble set kind = ?, answer = ?, done_by = case when ? then coalesce(done_by, ?) end, done_at = case when ? then coalesce(done_at, now()) end where id = ? and org_id = ?
                """, d.kind(), answer, done, me.getId(), done, id, me.getOrgId());
        if (n == 0) throw missing();
        audit.log("TROUBLE_ANSWERED", "trouble", id, "{\"done\":" + done + "}");
    }

    /** TR9: what is open, ready to be read, then copied. HYDRA sends nothing. */
    @Transactional(readOnly = true)
    public Support support(Authentication auth) {
        AppUser me = gerant(auth);
        SupportText text = new SupportText(jdbc.queryForList("""
                select full_name from app_user where org_id = ? union select name from party where org_id = ? union select name from project where org_id = ?
                union select name from cash_pot where org_id = ? union select name from organization where id = ?
                """, String.class, me.getOrgId(), me.getOrgId(), me.getOrgId(), me.getOrgId(), me.getOrgId()));
        List<Row> open = jdbc.query(ROW + " and t.done_at is null" + FIRST + " limit 100", TroubleService::row, me.getOrgId());
        StringBuilder s = new StringBuilder("HYDRA, soucis ouverts : " + open.size() + "\n");
        for (Row r : open) {
            s.append("\n- ").append(r.kind() == null ? "Pas encore trié" : KIND_WORDS.get(KINDS.indexOf(r.kind()))).append(", page ").append(r.page()).append(", ")
                    .append(AT.format(r.at().atZoneSameInstant(TUNIS))).append(", écran ").append(r.width() == null ? "inconnu" : r.width() + " px").append(", version ").append(r.server())
                    .append(r.front() == null ? "" : " / " + r.front()).append("\n  ").append(r.words() == null ? r.voiceErased() ? "une voix, supprimée après le délai" : "une voix, à écouter dans HYDRA" : text.clean(r.words()) + (r.voice() ? " (et une voix)" : ""));
        }
        return new Support(open.size(), s.append("\n").toString());
    }

    /** The home page of the gérant. */
    @Transactional(readOnly = true)
    public Todo todo(AppUser me) {
        if (!owner(me)) return new Todo(0, null);
        return jdbc.queryForObject("select count(*), min(created_at at time zone 'Africa/Tunis')::date from trouble where org_id = ? and done_at is null",
                (rs, i) -> new Todo(rs.getLong(1), rs.getObject(2, LocalDate.class)), me.getOrgId());
    }

    private static Row row(ResultSet rs, int i) throws SQLException {
        return new Row(rs.getObject("id", UUID.class), rs.getString("page"), rs.getString("page_name"), rs.getObject("width", Integer.class), rs.getString("front"), rs.getString("server"), rs.getString("words"),
                rs.getBoolean("voice"), rs.getBoolean("voice_erased"), rs.getString("by_name"), rs.getObject("created_at", OffsetDateTime.class), rs.getString("kind"), rs.getString("answer"), rs.getObject("done_at", OffsetDateTime.class));
    }

    private long count(String sql, Object... args) { return jdbc.queryForObject(sql, Long.class, args); }

    private AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(); }

    private AppUser gerant(Authentication auth) {
        AppUser me = me(auth);
        if (!owner(me)) throw new AccessDeniedException("Page réservée au gérant.");
        return me;
    }

    static boolean owner(AppUser me) { return Boolean.TRUE.equals(me.getIsOwner()); }

    private static ResourceNotFoundException missing() { return new ResourceNotFoundException("TROUBLE_NOT_FOUND", "Souci introuvable."); }

    private static String blank(String s) { return s == null || s.isBlank() ? null : s.trim(); }

    private static String cut(String s, int max) { String b = blank(s); return b == null || b.length() <= max ? b : b.substring(0, max); }
}
