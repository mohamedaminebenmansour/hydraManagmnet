package tn.hydra.letter;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;
import tn.hydra.common.PageResponse;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.letter.LetterRules.State;
import tn.hydra.user.AppUser;

import java.text.Normalizer;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** T95: the register: the letters of the chantiers a person sees, each with where it is. */
@Service
public class LetterQuery {

    public static final String READ = "LETTER_READ", WRITE = "LETTER_WRITE";

    public record LetterFile(UUID id, String kind, String name, boolean image) {}

    /** link: what the letter is about (a stop, a service order), in words. replies: the numbers of the letters that answer it. */
    public record Row(UUID id, UUID projectId, String projectName, String direction, String number, LocalDate datedOn, UUID partyId, String partyName, String partyAddress, String subject, String body,
                      String theirRef, String channel, LocalDate receivedOn, Integer answerDays, UUID replyToId, String replyTo, String replies, UUID stopId, UUID orderId, UUID claimId, String link, String closeNote,
                      State state, boolean proven, LocalDate due, boolean late, List<LetterFile> files, String by, String cancelReason, int version, boolean canWrite, String lang, LocalDate sentOn, String aboutKind, UUID aboutId, UUID aboutMarketId) {}

    public record Filter(List<String> project, List<String> state, List<String> direction, String q) {}

    public record Choice(UUID id, String label) {}

    private final JdbcTemplate jdbc;
    private final LetterSettings settings;
    private final PaperFiles files;

    public LetterQuery(JdbcTemplate jdbc, LetterSettings settings, PaperFiles files) {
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

    /** The register as an administration reads it: cancelled letters stay, with their number. */
    @Transactional(readOnly = true)
    public byte[] export(AppUser me, Filter f) {
        return ExcelTable.write("Registre des courriers", new String[] {"N°", "Sens", "Date", "Chantier", "Correspondant", "Objet", "Leur référence", "Moyen", "Reçu ou tamponné le", "État", "À faire avant le",
                "Répond à", "Réponse", "Fichiers", "Annulé, raison"}, filtered(me, f).stream().map(r -> new Object[] {r.number(), "OUT".equals(r.direction()) ? "Envoyé" : "Reçu", r.datedOn(), r.projectName(),
                r.partyName(), r.subject(), r.theirRef(), LetterWords.channel(r.channel()), r.receivedOn(), r.cancelReason() != null ? "Annulé" : LetterWords.state(r.state()), r.due(), r.replyTo(), r.replies(),
                (long) r.files().size(), r.cancelReason()}).toList());
    }

    private List<Row> filtered(AppUser me, Filter f) {
        List<String> words = f.q() == null ? List.of() : List.of(plain(f.q()).split("\\s+")).stream().filter(w -> !w.isEmpty()).toList();
        return read(me, null).stream().filter(r -> in(f.project(), r.projectName())).filter(r -> in(f.direction(), r.direction()))
                .filter(r -> in(f.state(), r.cancelReason() != null ? "CANCELLED" : r.state().name()) || (r.late() && f.state().contains("LATE")))
                .filter(r -> words.stream().allMatch(w -> plain(r.number() + " " + r.projectName() + " " + r.partyName() + " " + r.subject() + " " + r.theirRef()).contains(w))).toList();
    }

    private static boolean in(List<String> asked, String value) {
        List<String> given = asked == null ? List.of() : asked.stream().filter(v -> v != null && !v.isBlank()).toList();
        return given.isEmpty() || given.contains(value);
    }

    private static String plain(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
    }

    /** One letter this person sees, else 404. */
    @Transactional(readOnly = true)
    public Row one(AppUser me, UUID id) {
        return read(me, id).stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("LETTER_NOT_FOUND", "Courrier introuvable."));
    }

    /** The chantiers, and the office, where this person may write a letter. */
    @Transactional(readOnly = true)
    public List<Choice> projects(AppUser me) {
        return jdbc.query("select p.id, p.name from project p where p.org_id = ? and p.status = 'ACTIF' and (? or (hydra_has_permission(?, 'LETTER_WRITE') and hydra_sees_project(p.id, ?, 'LETTER_WRITE'))) order by p.name",
                (rs, n) -> new Choice(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId(), owner(me), me.getId(), me.getId());
    }

    @Transactional(readOnly = true)
    public DownloadFile file(AppUser me, UUID letterId, UUID fileId) {
        one(me, letterId);
        List<UUID> doc = jdbc.queryForList("select document_id from let_file where id = ? and letter_id = ? and org_id = ? and removed_at is null", UUID.class, fileId, letterId, me.getOrgId());
        return files.open(me.getOrgId(), doc.stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("FILE_NOT_FOUND", "Fichier introuvable.")));
    }

    private List<Row> read(AppUser me, UUID id) { return read(me, id, owner(me)); }

    /** T191 (RL10): a reminder, for the person who follows the thing it is about: RemindService asked that right. Null: not a reminder. */
    @Transactional(readOnly = true)
    public Row reminder(AppUser me, UUID id) { return read(me, id, true).stream().filter(r -> r.aboutKind() != null).findFirst().orElse(null); }

    /** all: every chantier of the company; the right was asked before. */
    private List<Row> read(AppUser me, UUID id, boolean all) {
        int stampDays = settings.of(me.getOrgId()).stampDays();
        LocalDate today = LetterWords.today();
        Map<UUID, List<LetterFile>> papers = new HashMap<>();
        jdbc.query("""
                select f.letter_id, f.id, f.kind, d.title, coalesce(r.mime_type, '') from let_file f join document d on d.id = f.document_id left join document_revision r on r.document_id = d.id
                 where f.org_id = ? and f.removed_at is null and (?::uuid is null or f.letter_id = ?) order by f.created_at
                """, rs -> { papers.computeIfAbsent(rs.getObject(1, UUID.class), k -> new ArrayList<>()).add(new LetterFile(rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4),
                rs.getString(5).startsWith("image/"))); }, me.getOrgId(), id, id);
        return jdbc.query("""
                select l.id, l.project_id, p.name, l.direction, l.number, l.dated_on, l.party_id, l.party_name, l.party_address, l.subject, l.body, l.their_ref, l.channel, l.received_on, l.answer_days,
                       l.reply_to_id, coalesce(a.number, a.subject), (select string_agg(b.number, ', ' order by b.dated_on, b.number) from let_letter b
                          where b.reply_to_id = l.id and b.number is not null and b.cancelled_at is null),
                       l.stop_id, l.order_id, coalesce('Arrêt du ' || to_char(s.started_on, 'DD/MM/YYYY') || ' : ' || c.label,
                          'Ordre de service ' || coalesce('n°' || o.number || ' ', '') || 'du ' || to_char(o.dated_on, 'DD/MM/YYYY'),
                          case l.about_kind when 'CLIENT_BILL' then 'Relance : décompte n° ' || (select e.number from mkt_decompte e where e.id = l.about_id)
                             when 'SUPPLIER_ORDER' then 'Relance : commande ' || (select coalesce(e.number, e.reference, '') from purchase_order e where e.id = l.about_id)
                             when 'SUB_CONTRACT' then 'Relance : contrat ' || (select coalesce(e.reference, '') from sub_contract e where e.id = l.about_id) end,
                          case q.kind when 'ADVANCE' then 'Avance' when 'PRICE_UPDATE' then 'Actualisation des prix' when 'LATE_INTEREST' then 'Intérêts de retard' when 'INDEMNITY' then 'Indemnité d''arrêt' when 'EXTRA_WORK' then 'Travaux en plus' end),
                       l.close_note, l.closed_on is not null, l.issued_at is not null, coalesce(u.full_name, u.email), l.cancel_reason, l.version,
                       p.may_write, l.claim_id, l.lang, l.sent_on, l.about_kind, l.about_id, (select e.market_id from mkt_decompte e where l.about_kind = 'CLIENT_BILL' and e.id = l.about_id)
                  from let_letter l
                  -- T187: the rights are the ones of the chantier: asked once per chantier, never once per line
                  join (with once as materialized (select r.id, r.name, ? or hydra_sees_project(r.id, ?, 'LETTER_READ') as may_read, ? or (hydra_has_permission(?, 'LETTER_WRITE') and hydra_sees_project(r.id, ?, 'LETTER_WRITE')) as may_write
                          from project r where r.org_id = ?) select * from once) p on p.id = l.project_id
                  left join let_letter a on a.id = l.reply_to_id left join mkt_stop s on s.id = l.stop_id left join mkt_stop_cause c on c.id = s.cause_id
                  left join mkt_service_order o on o.id = l.order_id left join mkt_claim q on q.id = l.claim_id left join app_user u on u.id = l.created_by
                 where l.org_id = ? and p.may_read %s
                 order by (l.number is null) desc, l.dated_on desc, l.created_at desc
                """.formatted(id == null ? "" : "and l.id = '" + id + "'"), (rs, n) -> {
            UUID letter = rs.getObject(1, UUID.class);
            List<LetterFile> mine = papers.getOrDefault(letter, List.of());
            boolean out = "OUT".equals(rs.getString(4)), dead = rs.getString(26) != null;
            LocalDate dated = rs.getObject(6, LocalDate.class), received = rs.getObject(14, LocalDate.class);
            Integer answerDays = rs.getObject(15, Integer.class);
            String replies = rs.getString(18);
            LetterRules.Read r = LetterRules.read(new LetterRules.Facts(out, rs.getBoolean(24), dated, mine.stream().anyMatch(f -> "STAMPED".equals(f.kind())), received, answerDays, replies != null,
                    dead || rs.getBoolean(23)), new LetterRules.Reminder(rs.getString(32) != null, rs.getObject(31, LocalDate.class)), stampDays, today);
            return new Row(letter, rs.getObject(2, UUID.class), rs.getString(3), rs.getString(4), rs.getString(5), dated, rs.getObject(7, UUID.class), rs.getString(8), rs.getString(9), rs.getString(10),
                    rs.getString(11), rs.getString(12), rs.getString(13), received, answerDays, rs.getObject(16, UUID.class), rs.getString(17), replies, rs.getObject(19, UUID.class), rs.getObject(20, UUID.class), rs.getObject(29, UUID.class),
                    rs.getString(21), rs.getString(22), r.state(), r.proven(), r.due(), r.late(), mine, rs.getString(25), rs.getString(26), rs.getInt(27), rs.getBoolean(28),
                    rs.getString(30), rs.getObject(31, LocalDate.class), rs.getString(32), rs.getObject(33, UUID.class), rs.getObject(34, UUID.class));
        }, all, me.getId(), all, me.getId(), me.getId(), me.getOrgId(), me.getOrgId());
    }

    static boolean owner(AppUser me) {
        return Boolean.TRUE.equals(me.getIsOwner());
    }

    /** « À faire »: ours to prove or to chase, theirs to answer. Only for who writes letters. */
    @Transactional(readOnly = true)
    public List<Row> toDo(AppUser me) {
        return read(me, null).stream().filter(Row::canWrite).filter(r -> r.cancelReason() == null)
                .filter(r -> r.state() == State.TO_PROVE || r.state() == State.TO_ANSWER || (r.state() == State.WAITING && r.late())).toList();
    }
}
