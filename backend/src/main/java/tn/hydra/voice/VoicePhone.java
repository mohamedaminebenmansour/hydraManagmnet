package tn.hydra.voice;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.field.SiteEntryIntake.FromPhone;
import tn.hydra.history.ChangeContext;
import tn.hydra.user.AppUser;

/**
 * T183 (docs/modules/field/dire-telephone.md): « Dire » in the phone app. The message arrives first, its sounds follow one by one; the phone sends
 * again until it knows that all is here, so everything can arrive twice, late, or after the office has finished.
 */
@Service
public class VoicePhone {

    /** message: its id is the one of the sending. repliesTo: the message whose question is answered; then only id, words and prints are read. prints: of its sounds. */
    public record Sent(VoiceIntake.NewMessage message, UUID repliesTo, List<String> prints) {}

    private record Known(UUID message, UUID author) {}

    private final JdbcTemplate jdbc;
    private final ChangeContext context;
    private final VoiceAccess access;
    private final VoiceParts parts;
    private final VoiceIntake intake;
    private final EventLogService audit;

    public VoicePhone(JdbcTemplate jdbc, ChangeContext context, VoiceAccess access, VoiceParts parts, VoiceIntake intake, EventLogService audit) {
        this.jdbc = jdbc;
        this.context = context;
        this.access = access;
        this.parts = parts;
        this.intake = intake;
        this.audit = audit;
    }

    /** False: this person sent it before. */
    @Transactional
    public boolean receive(Authentication auth, Sent s, FromPhone from) {
        AppUser me = access.me(auth);
        UUID id = s.message().id();
        context.notedAt(s.message().saidAt());
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "site_message_phone:" + id);
        List<UUID> before = jdbc.queryForList("select author_id from site_message_phone where id = ?", UUID.class, id);
        if (!before.isEmpty()) {
            if (!before.getFirst().equals(me.getId())) throw new BusinessRuleException("ENTRY_ID_USED", "Cet identifiant est déjà utilisé.");
            return false;
        }
        List<String> prints = s.prints() == null ? List.of() : s.prints().stream().map(String::toLowerCase).toList();
        if (prints.size() > from.files() || prints.stream().anyMatch(p -> !p.matches("[0-9a-f]{64}"))) throw new BadRequestException("MEDIA_DAMAGED", "L'empreinte d'un fichier est illisible.");
        if (s.repliesTo() != null) {
            reply(auth, me, s, from, prints);
            return true;
        }
        if (s.message().projectId() == null) throw new BadRequestException("PROJECT_REQUIRED", "Choisissez un chantier.");
        VoiceIntake.Kept kept = intake.keep(auth, me, s.message(), List.of(), from.files(), prints);
        String word = kept.already() ? VoiceParts.words(s.message().note(), 2000) : null;
        if (word != null) parts.add(auth, me, kept.id(), s.message().projectId(), "IN", word, List.of());          // the voice is known, his word is not
        write(me, id, kept.id(), kept.already() ? "AGAIN" : "MESSAGE", s.message().saidAt(), from, prints);
        return true;
    }

    /** DT-8: made without network, it can arrive when nothing is asked any more. What he said is kept, and somebody listens. */
    private void reply(Authentication auth, AppUser me, Sent s, FromPhone from, List<String> prints) {
        UUID message = s.repliesTo();
        access.requireSeen(me, message);
        if (!access.yes("select sender_id = ? or added_by = ? from site_message where id = ?", me.getId(), me.getId(), message)) throw new BusinessRuleException("NOT_YOURS", "La question est pour la personne qui a parlé.");
        String words = VoiceParts.words(s.message().note(), 2000);
        if (words == null && from.files() == 0) throw new BadRequestException("MESSAGE_EMPTY", "Écrivez un mot ou parlez.");
        write(me, s.message().id(), message, "REPLY", s.message().saidAt(), from, prints);
        parts.add(auth, me, message, project(message), "IN", words, List.of());
        if (words != null) wake(message);
        audit.log("VOICE_REPLIED", "site_message", message, "{\"phone\":true}");
    }

    /** False: this file is already here. */
    @Transactional
    public boolean receiveFile(Authentication auth, UUID entry, UUID media, MultipartFile f) {
        AppUser me = access.me(auth);
        Known k = jdbc.query("select message_id, author_id from site_message_phone where id = ? and org_id = ?", (rs, i) -> new Known(rs.getObject(1, UUID.class), rs.getObject(2, UUID.class)), entry, me.getOrgId())
                .stream().filter(x -> x.author().equals(me.getId())).findFirst().orElseThrow(() -> new ResourceNotFoundException("ENTRY_NOT_FOUND", "La saisie de ce fichier n'est pas encore arrivée."));
        jdbc.queryForList("select 1 from site_message where id = ? for update", k.message());
        if (access.yes("select exists (select 1 from site_message_part where id = ?)", media)) return false;
        List<VoiceParts.Piece> piece = parts.read(List.of(f));
        String print = piece.getFirst().sha256();
        if (print != null && access.yes("select exists (select 1 from site_message_part where message_id = ? and sha256 = ?)", k.message(), print)) return false;
        parts.add(auth, me, k.message(), project(k.message()), "IN", null, piece, media, entry);
        if (print != null) wake(k.message());
        return true;
    }

    /** DT-2, DT-3: there is something new to hear. A message that was finished comes back to everybody who listens. */
    private void wake(UUID message) {
        jdbc.update("""
                update site_message set status = 'OPEN', waits_since = now(), end_reason = null, ended_by = null, ended_at = null,
                       held_by = case when ended_at is null then held_by end, held_at = case when ended_at is null then held_at end,
                       given_by = case when ended_at is null then given_by end, given_at = case when ended_at is null then given_at end, given_word = case when ended_at is null then given_word end
                 where id = ?
                """, message);
    }

    private UUID project(UUID message) { return jdbc.queryForObject("select project_id from site_message where id = ?", UUID.class, message); }

    private void write(AppUser me, UUID id, UUID message, String kind, Instant captured, FromPhone from, List<String> prints) {
        jdbc.update("""
                insert into site_message_phone (id, org_id, message_id, kind, phone_id, author_id, captured_at, clock_gap_seconds, lat, lng, accuracy_m, position_at, position_mocked, files_expected, prints)
                values (?, ?, ?, ?, ?, ?, least(?, now()), ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, me.getOrgId(), message, kind, from.phoneId(), me.getId(), Timestamp.from(captured == null ? Instant.now() : captured), from.clockGap(), from.lat(), from.lng(), from.accuracyM(),
                from.positionAt() == null ? null : Timestamp.from(from.positionAt()), from.mocked(), from.files(), prints.toArray(String[]::new));
    }
}
