package tn.hydra.voice;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.answer.SoundStore;
import tn.hydra.common.ExcelTable;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.ticket.TicketStatus;
import tn.hydra.user.AppUser;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** T176 « À écouter »: the list, one message, its sounds. The list never reads a sound, and never says an amount. */
@Service
public class VoiceQuery {

    /** coming: a file is still on the phone (T183). clock: the phone had a wrong hour. where: one line, where the message is. sound: the first one, to play from the line. became: what it became, in words. mine: I said it or added it.
     *  taken: somebody else has it in hand. */
    public record Row(UUID id, UUID projectId, String projectName, String source, String sender, UUID partyId, String kind, boolean urgent, String state, boolean late, String note, UUID sound, int sounds,
                      int photos, Instant saidAt, String saidHow, Instant receivedAt, String addedBy, String where, String became, boolean mine, boolean taken, boolean coming, boolean clock) {}

    public record Page(List<Row> items, long total, int page, int size, long open, long late) {}

    public record Filter(UUID projectId, UUID who, String source, String kind, Boolean urgent, String state, String view, LocalDate from, LocalDate to, String q) {}

    /** T186. erased: the sound does not exist any more; by is empty when the delay of the company deleted it. */
    public record Hidden(String by, Instant at, String why, boolean erased) {}

    /** way: IN, ASK, ANSWER. type: a sound when it begins with audio/, a photo when it is « photo », empty for words. hidden: the line stays, nobody hears it. */
    public record Part(UUID id, String way, String words, String type, String by, Instant at, Hidden hidden) {}

    /** kind: NEED or PROBLEM. state: the code of the request; the word of the problem. */
    public record Link(UUID id, String kind, String title, String state, boolean known, boolean opens) {}

    /** What this person may do now. holder: somebody else has it in hand; take it in his place first. */
    public record May(boolean work, boolean need, boolean problem, boolean reply, boolean reopen, String holder, boolean listens, boolean gerant) {}

    /** « Confier à… ». */
    public record Given(String by, Instant at, String word, boolean mine) {}

    public record Detail(Row row, UUID senderId, Given given, List<Part> parts, List<Link> links, May may, String heardBy, Instant heardAt, String endedBy, Instant endedAt) {}

    public record Choice(UUID id, String label) {}

    /** kind: USER, PARTY or NAME (id empty; partyId: the subcontractor he works for). projectId: his last message, or his only chantier. projects: where a subcontractor has a contract. */
    public record Sender(String kind, UUID id, String label, UUID projectId, List<UUID> projects, UUID partyId, String party) {}

    public record Start(List<Choice> sites, List<Sender> senders, boolean listens, boolean named) {}

    public record Known(UUID id, String kind, String title, String state) {}

    public record Sound(String contentType, byte[] content, DownloadFile photo) {}

    /** The message a request or a problem comes from. erased: it had a sound, and it was deleted. */
    public record Origin(UUID id, String sender, UUID sound, boolean erased, Instant saidAt) {}

    private static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");
    private static final DateTimeFormatter HOUR = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final Map<String, String> KIND = Map.of("MATERIAL", "Matériel", "MACHINE", "Engin", "PEOPLE", "Personnes", "PROBLEM", "Problème", "DANGER", "Danger");
    static final String SENDER = "hydra_speaker(coalesce(su.full_name, su.email), sp.name, m.sender_name)";

    private final JdbcTemplate jdbc;
    private final VoiceAccess access;
    private final PaperFiles papers;
    private final SoundStore store;

    public VoiceQuery(JdbcTemplate jdbc, VoiceAccess access, PaperFiles papers, SoundStore store) {
        this.jdbc = jdbc;
        this.access = access;
        this.papers = papers;
        this.store = store;
    }

    private static final String ROWS = """
            select m.id, m.project_id, p.name as project_name, m.source, %s as sender, m.sender_id, m.party_id, m.kind, m.urgent, m.status, m.late, m.said_at, m.said_how, m.created_at, m.waits_since,
                   m.end_reason, m.added_by, m.heard_at, m.ended_at, coalesce(ab.full_name, ab.email) as added_name, coalesce(hb.full_name, hb.email) as held_name, coalesce(hr.full_name, hr.email) as heard_name,
                   coalesce(eb.full_name, eb.email) as ended_name, coalesce(gb.full_name, gb.email) as given_name, m.given_at, m.given_word, x.note, x.sound, x.sounds, x.photos, l.became, m.held_by, m.org_id, coalesce(h.coming, false) as coming, coalesce(h.clock, false) as clock
              from site_message_now m join project p on p.id = m.project_id join app_user ab on ab.id = m.added_by
              left join app_user su on su.id = m.sender_id left join party sp on sp.id = m.party_id left join app_user hb on hb.id = m.held_by
              left join app_user hr on hr.id = m.heard_by left join app_user eb on eb.id = m.ended_by left join app_user gb on gb.id = m.given_by
              cross join lateral (select (array_agg(c.words order by c.position) filter (where c.words is not null and c.way = 'IN'))[1] as note,
                                         (array_agg(c.id order by c.position) filter (where c.playable and c.way = 'IN'))[1] as sound,
                                         count(c.content_type) as sounds, count(c.document_id) as photos from site_message_part c where c.message_id = m.id) x
              left join lateral (select string_agg(case k.kind when 'NEED' then concat_ws(' ', trim(to_char(r.quantity, 'FM999999990.999'), '.'), r.unit, r.what) else t.title end, ' ; ' order by k.created_at) filter (where r.status is distinct from 'CANCELLED') as became
                                   from site_message_link k left join site_request r on k.kind = 'NEED' and r.id = k.target_id left join ticket t on k.kind = 'PROBLEM' and t.id = k.target_id
                                  where k.message_id = m.id) l on true
              left join lateral (select bool_or(h.files_expected > (select count(*) from site_message_part c where c.message_id = h.message_id and (c.phone_entry_id = h.id or c.sha256 = any (h.prints)))) as coming,
                                        bool_or(h.kind = 'MESSAGE' and abs(h.clock_gap_seconds) > 300) as clock from site_message_phone h where h.message_id = m.id) h on true
             where m.org_id = ? and hydra_sees_message(m.id, ?)
            """.formatted(SENDER);

    // ── The list ────────────────────────────────────────────────────────────────────────────────────

    /** Danger first, then urgent, then who waits the longest. What is finished comes after, the last one first. */
    @Transactional(readOnly = true)
    public Page page(Authentication auth, Filter f, int page, int size) {
        AppUser me = access.me(auth);
        int p = Math.max(page, 0), s = size <= 0 || size > 200 ? 50 : size;
        List<Object> args = new ArrayList<>();
        String from = where(me, f, args);
        List<Row> rows = jdbc.query("select * " + from + " order by " + OPEN + " desc, (" + OPEN + " and kind is not distinct from 'DANGER') desc, (" + OPEN + " and urgent) desc, case when " + OPEN
                + " then waits_since end, created_at desc, id limit " + s + " offset " + (long) p * s, (rs, i) -> row(rs, me), args.toArray());
        return jdbc.queryForObject("select count(*), count(*) filter (where " + OPEN + "), count(*) filter (where late) " + from,
                (rs, i) -> new Page(rows, rs.getLong(1), p, s, rs.getLong(2), rs.getLong(3)), args.toArray());
    }

    @Transactional(readOnly = true)
    public byte[] export(Authentication auth, Filter f) {
        AppUser me = access.me(auth);
        List<Object> args = new ArrayList<>();
        String from = where(me, f, args);
        List<Object[]> rows = jdbc.query("select * " + from + " order by created_at desc, id limit 20000", (rs, i) -> row(rs, me), args.toArray()).stream()
                .map(r -> new Object[] {hour(r.saidAt()), hour(r.receivedAt()), source(r.source()), r.sender(), r.addedBy(), r.projectName(), r.kind() == null ? "" : KIND.get(r.kind()), r.urgent() ? "Oui" : "",
                        r.note(), r.where(), r.became(), r.late() ? "Oui" : ""}).toList();
        return ExcelTable.write("Messages", new String[] {"Dit le", "Reçu le", "Par", "Qui", "Ajouté par", "Chantier", "Type", "Urgent", "Mot", "Où ça en est", "Devenu", "En retard"}, rows);
    }

    private static final String OPEN = "(status in ('OPEN', 'ASKED'))";

    private static String where(AppUser me, Filter f, List<Object> args) {
        args.addAll(List.of(me.getOrgId(), me.getId()));
        StringBuilder w = new StringBuilder(" from (" + ROWS + ") x where true");
        and(w, args, " and project_id = ?", f.projectId());
        if (f.who() != null) { w.append(" and ? in (sender_id, party_id)"); args.add(f.who()); }
        and(w, args, " and source = ?", blank(f.source()));
        if ("NONE".equals(f.kind())) w.append(" and kind is null"); else and(w, args, " and kind = ?", blank(f.kind()));
        if (Boolean.TRUE.equals(f.urgent())) w.append(" and urgent");
        switch (f.state() == null ? "" : f.state()) {
            case "" -> { }
            case "WAITING" -> w.append(" and ").append(OPEN);
            case "LATE" -> w.append(" and late");
            case "OPEN", "ASKED", "DONE", "ANSWERED", "CLOSED" -> { w.append(" and status = ?"); args.add(f.state()); }
            default -> throw new BadRequestException("STATE_UNKNOWN", "État inconnu : " + f.state());
        }
        if ("mine".equals(f.view())) { w.append(" and ? in (sender_id, added_by)"); args.add(me.getId()); }
        if ("todo".equals(f.view())) {
            w.append(" and ").append(OPEN).append("""
                     and (status = 'OPEN' or sender_id is null) and id in (select k.id from site_message k
                       join (with once as materialized (select * from (select distinct project_id, held_by from site_message where org_id = ? and status in ('OPEN', 'ASKED') offset 0) t
                              where hydra_message_turn(t.project_id, t.held_by, ?)) select * from once) o on o.project_id = k.project_id and o.held_by is not distinct from k.held_by where k.org_id = ?)""");
            args.addAll(List.of(me.getOrgId(), me.getId(), me.getOrgId()));
        }
        if (f.from() != null) { w.append(" and said_at >= ?"); args.add(Timestamp.from(f.from().atStartOfDay(TUNIS).toInstant())); }
        if (f.to() != null) { w.append(" and said_at < ?"); args.add(Timestamp.from(f.to().plusDays(1).atStartOfDay(TUNIS).toInstant())); }
        if (blank(f.q()) != null) {
            w.append(" and (lower(concat_ws(' ', sender, project_name, became, end_reason)) like ? or exists (select 1 from site_message_part c where c.message_id = x.id and lower(c.words) like ?))");
            String like = "%" + f.q().trim().toLowerCase(Locale.FRENCH).replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
            args.add(like);
            args.add(like);
        }
        return w.toString();
    }

    private static void and(StringBuilder w, List<Object> args, String sql, Object value) { if (value != null) { w.append(sql); args.add(value); } }

    private static Row row(ResultSet rs, AppUser me) throws SQLException {
        UUID sender = rs.getObject("sender_id", UUID.class), held = rs.getObject("held_by", UUID.class);
        return new Row(rs.getObject("id", UUID.class), rs.getObject("project_id", UUID.class), rs.getString("project_name"), rs.getString("source"), rs.getString("sender"), rs.getObject("party_id", UUID.class),
                rs.getString("kind"), rs.getBoolean("urgent"), rs.getString("status"), rs.getBoolean("late"), rs.getString("note"), rs.getObject("sound", UUID.class), rs.getInt("sounds"), rs.getInt("photos"),
                instant(rs, "said_at"), rs.getString("said_how"), instant(rs, "created_at"), rs.getString("added_name"), where(rs), rs.getString("became"),
                me.getId().equals(sender) || me.getId().equals(rs.getObject("added_by", UUID.class)), held != null && !held.equals(me.getId()), rs.getBoolean("coming"), rs.getBoolean("clock"));
    }

    /** VM-7: one line for who said it and for who listens. */
    private static String where(ResultSet rs) throws SQLException {
        String held = rs.getString("held_name"), heard = rs.getString("heard_name"), became = rs.getString("became"), given = rs.getString("given_name");
        return switch (rs.getString("status")) {
            case "OPEN" -> rs.getBoolean("coming") && rs.getInt("sounds") == 0 ? "La voix est encore sur le téléphone de " + rs.getString("added_name") + ". Elle arrivera seule." : became != null ? "Commencé par " + held + "." : given != null ? "Confié à " + held + " par " + given + (heard == null ? ", pas encore écouté." : ".") : heard == null ? "Envoyé, pas encore écouté." : "Écouté par " + heard + (held == null || held.equals(heard) ? "." : ", pris par " + held + ".");
            case "ASKED" -> "Une question attend la réponse de " + rs.getString("sender") + ".";
            case "DONE" -> became == null ? "La demande a été retirée." : "Devenu : " + became + ".";
            case "ANSWERED" -> "Répondu par " + rs.getString("ended_name") + ".";
            default -> "Fermé par " + rs.getString("ended_name") + " : " + rs.getString("end_reason");
        };
    }

    // ── One message ─────────────────────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Detail detail(Authentication auth, UUID id) {
        AppUser me = access.me(auth);
        access.requireSeen(me, id);
        List<Part> parts = jdbc.query("""
                select c.id, c.way, c.words, coalesce(c.content_type, case when c.document_id is not null then 'photo' end) as type, coalesce(u.full_name, u.email) as by, c.created_at,
                       coalesce(h.full_name, h.email) as hidden_name, coalesce(c.erased_at, c.hidden_at) as hidden_on, c.hidden_why, c.erased_at is not null as erased
                  from site_message_part c join app_user u on u.id = c.created_by left join app_user h on h.id = coalesce(c.erased_by, c.hidden_by) where c.message_id = ? order by c.position
                """, (rs, i) -> new Part(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4), rs.getString(5), instant(rs, "created_at"),
                instant(rs, "hidden_on") == null ? null : new Hidden(rs.getString("hidden_name"), instant(rs, "hidden_on"), rs.getString("hidden_why"), rs.getBoolean("erased"))), id);
        return jdbc.queryForObject("select * from (" + ROWS + ") x where id = ?", (rs, i) -> {
            Row row = row(rs, me);
            boolean open = "OPEN".equals(row.state()) || "ASKED".equals(row.state()), listens = access.listens(me, row.projectId()), work = open && listens;
            UUID holder = rs.getObject("held_by", UUID.class), sender = rs.getObject("sender_id", UUID.class);
            May may = new May(work, work && access.yes("select hydra_has_permission(?, 'FIELD_CREATE') and hydra_sees_project(?, ?, 'FIELD_CREATE')", me.getId(), row.projectId(), me.getId()),
                    work && access.yes("select hydra_has_permission(?, 'TICKET_WRITE')", me.getId()), "ASKED".equals(row.state()) && (work || me.getId().equals(sender)), !open && listens,
                    open && holder != null && !holder.equals(me.getId()) ? rs.getString("held_name") : null, listens, Boolean.TRUE.equals(me.getIsOwner()));
            Instant given = instant(rs, "given_at");
            return new Detail(row, sender, given == null ? null : new Given(rs.getString("given_name"), given, rs.getString("given_word"), me.getId().equals(holder)), parts, links(me, id), may, rs.getString("heard_name"), instant(rs, "heard_at"), rs.getString("ended_name"), instant(rs, "ended_at"));
        }, me.getOrgId(), me.getId(), id);
    }

    /** opens: this person may open the record itself. */
    private List<Link> links(AppUser me, UUID id) {
        return jdbc.query("""
                select l.target_id, l.kind, case l.kind when 'NEED' then concat_ws(' ', trim(to_char(r.quantity, 'FM999999990.999'), '.'), r.unit, r.what) else t.title end as title, coalesce(r.stage, r.state, t.status) as state, l.known,
                       case l.kind when 'NEED' then hydra_sees_request(l.target_id, ?) else hydra_has_permission(?, 'TICKET_READ') and hydra_sees_project(t.project_id, ?, 'TICKET_READ') end as opens
                  from site_message_link l left join site_request_now r on l.kind = 'NEED' and r.id = l.target_id left join ticket t on l.kind = 'PROBLEM' and t.id = l.target_id
                 where l.message_id = ? order by l.created_at, l.target_id
                """, (rs, i) -> new Link(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), "PROBLEM".equals(rs.getString(2)) ? TicketStatus.from(rs.getString(4)).label() : rs.getString(4),
                rs.getBoolean(5), rs.getBoolean(6)), me.getId(), me.getId(), me.getId(), id);
    }

    @Transactional(readOnly = true)
    public Sound sound(Authentication auth, UUID id, UUID part) {
        AppUser me = access.me(auth);
        access.requireSeen(me, id);
        return jdbc.query("select content_type, content, document_id, storage_key, sha256 from site_message_part where id = ? and message_id = ? and org_id = ? and (playable or document_id is not null)", (rs, i) -> {
            UUID document = rs.getObject(3, UUID.class);
            return new Sound(rs.getString(1), document != null ? null : store.read(rs.getBytes(2), rs.getString(4), rs.getString(5)), document == null ? null : papers.open(me.getOrgId(), document));
        }, part, id, me.getOrgId()).stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("VOICE_NOT_FOUND", "Message vocal introuvable."));
    }

    /** « Dit par… » beside a request or a problem. Empty when it was typed, or when this person may not hear it. */
    @Transactional(readOnly = true)
    public List<Origin> origins(Authentication auth, UUID target) {
        AppUser me = access.me(auth);
        return jdbc.query("select m.id, " + SENDER + """
                , (select c.id from site_message_part c where c.message_id = m.id and c.way = 'IN' and c.playable order by c.position limit 1),
                       exists (select 1 from site_message_part c where c.message_id = m.id and c.way = 'IN' and c.erased_at is not null), m.said_at
                  from site_message_link l join site_message m on m.id = l.message_id left join app_user su on su.id = m.sender_id left join party sp on sp.id = m.party_id
                 where l.org_id = ? and l.target_id = ? and hydra_sees_message(m.id, ?) order by m.said_at
                """, (rs, i) -> new Origin(rs.getObject(1, UUID.class), rs.getString(2), rs.getObject(3, UUID.class), rs.getBoolean(4), rs.getTimestamp(5).toInstant()), me.getOrgId(), target, me.getId());
    }

    // ── The forms ───────────────────────────────────────────────────────────────────────────────────

    @Transactional(readOnly = true)
    public Start start(Authentication auth) {
        AppUser me = access.me(auth);
        List<Choice> sites = jdbc.query("select p.id, p.name from project p where p.org_id = ? and " + VoiceAccess.SENDS + " order by p.name",
                (rs, i) -> new Choice(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId(), me.getId(), me.getId(), me.getId());
        if (sites.isEmpty()) return new Start(sites, List.of(), false, true);
        UUID[] ids = sites.stream().map(Choice::id).toArray(UUID[]::new);
        Map<UUID, UUID> last = jdbc.queryForList("""
                select distinct on (coalesce(m.sender_id, m.party_id)) coalesce(m.sender_id, m.party_id) as who, m.project_id from site_message m
                 where m.org_id = ? and m.project_id = any (?) and m.sender_name is null order by coalesce(m.sender_id, m.party_id), m.created_at desc
                """, me.getOrgId(), ids).stream().collect(Collectors.toMap(r -> (UUID) r.get("who"), r -> (UUID) r.get("project_id")));
        List<Sender> senders = new ArrayList<>(jdbc.query("""
                select u.id, coalesce(u.full_name, u.email), array_agg(distinct x.project_id) from app_user u join project_member x on x.user_id = u.id and x.project_id = any (?)
                 where u.org_id = ? and u.is_active and u.id <> ? group by u.id order by 2
                """, (rs, i) -> sender("USER", rs, last), ids, me.getOrgId(), me.getId()));
        senders.addAll(jdbc.query("""
                select t.id, t.name, array_agg(distinct c.project_id) from sub_contract c join party t on t.id = c.party_id
                 where c.org_id = ? and c.project_id = any (?) and c.archived_at is null group by t.id order by 2
                """, (rs, i) -> sender("PARTY", rs, last), me.getOrgId(), ids));
        senders.addAll(jdbc.query("""
                select distinct on (lower(m.sender_name), m.party_id) m.sender_name, m.project_id, m.party_id, t.name,
                       (select array_agg(distinct c.project_id) from sub_contract c where c.org_id = m.org_id and c.party_id = m.party_id and c.project_id = any (?) and c.archived_at is null)
                  from site_message m left join party t on t.id = m.party_id
                 where m.org_id = ? and m.project_id = any (?) and m.sender_name is not null and hydra_sees_message(m.id, ?) order by lower(m.sender_name), m.party_id, m.created_at desc limit 200
                """, (rs, i) -> new Sender("NAME", null, rs.getString(1), rs.getObject(2, UUID.class), rs.getArray(5) == null ? List.of() : List.of((UUID[]) rs.getArray(5).getArray()),
                rs.getObject(3, UUID.class), rs.getString(4)), ids, me.getOrgId(), ids, me.getId()));
        boolean named = access.yes("select exists (select 1 from voice_setting where org_id = ? and listener_id is not null)", me.getOrgId());
        return new Start(sites, senders, access.yes("select hydra_has_permission(?, 'VOICE_LISTEN')", me.getId()), named);
    }

    private static Sender sender(String kind, ResultSet rs, Map<UUID, UUID> last) throws SQLException {
        UUID id = rs.getObject(1, UUID.class);
        List<UUID> projects = List.of((UUID[]) rs.getArray(3).getArray());
        return new Sender(kind, id, rs.getString(2), last.getOrDefault(id, projects.size() == 1 ? projects.getFirst() : null), projects, null, null);
    }

    /** « Déjà connu »: the requests and the problems of this chantier that are not finished, the last first. */
    @Transactional(readOnly = true)
    public List<Known> known(Authentication auth, UUID id) {
        AppUser me = access.me(auth);
        access.requireSeen(me, id);
        return jdbc.query("""
                select x.* from site_message m cross join lateral (
                  select r.id, 'NEED' as kind, concat_ws(' ', trim(to_char(r.quantity, 'FM999999990.999'), '.'), r.unit, r.what) as title, coalesce(r.stage, r.state) as state, r.created_at from site_request_now r
                   where r.org_id = m.org_id and r.project_id = m.project_id and (r.state in ('DECIDE', 'SERVE') or r.state = 'DONE' and r.created_at > now() - interval '30 days') and hydra_sees_request(r.id, ?)
                  union all
                  select t.id, 'PROBLEM', t.title, t.status, t.created_at from ticket t
                   where t.org_id = m.org_id and t.project_id = m.project_id and t.type = 'PROBLEME' and t.created_at > now() - interval '90 days'
                     and hydra_has_permission(?, 'TICKET_READ') and hydra_sees_project(t.project_id, ?, 'TICKET_READ')) x
                 where m.id = ? and m.org_id = ? and not exists (select 1 from site_message_link l where l.message_id = m.id and l.target_id = x.id) order by x.created_at desc limit 100
                """, (rs, i) -> new Known(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), "PROBLEM".equals(rs.getString(2)) ? TicketStatus.from(rs.getString(4)).label() : rs.getString(4)),
                me.getId(), me.getId(), me.getId(), id, me.getOrgId());
    }

    private static String source(String s) { return switch (s) { case "SAID" -> "HYDRA"; case "WHATSAPP" -> "WhatsApp"; default -> "Téléphone"; }; }
    private static String hour(Instant at) { return LocalDateTime.ofInstant(at, TUNIS).format(HOUR); }
    private static String blank(String s) { return s == null || s.isBlank() ? null : s; }
    private static Instant instant(ResultSet rs, String column) throws SQLException { Timestamp t = rs.getTimestamp(column); return t == null ? null : t.toInstant(); }
}
