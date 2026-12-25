package tn.hydra.voice;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.user.AppUser;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** T176 « Dire », « Ajouter un message reçu », « Noter un appel »: a message arrives. It moves no stock, no order and no money (VM-1). */
@Service
public class VoiceIntake {

    /** source: SAID (me, now), WHATSAPP or CALL (somebody else, added by me): then one of senderId, partyId, senderName. saidHow: PHONE, FILE or PERSON. */
    public record NewMessage(UUID id, UUID projectId, String source, UUID senderId, UUID partyId, String senderName, Instant saidAt, String saidHow, String kind, Boolean urgent, String note) {}

    /** already: every sound of it was here before on this chantier; id is the first message, empty when this person may not hear it. */
    public record Kept(UUID id, boolean already) {}

    static final Set<String> KINDS = Set.of("MATERIAL", "MACHINE", "PEOPLE", "PROBLEM", "DANGER");

    private final JdbcTemplate jdbc;
    private final VoiceAccess access;
    private final VoiceParts parts;
    private final EventLogService audit;

    public VoiceIntake(JdbcTemplate jdbc, VoiceAccess access, VoiceParts parts, EventLogService audit) {
        this.jdbc = jdbc;
        this.access = access;
        this.parts = parts;
        this.audit = audit;
    }

    @Transactional
    public Kept receive(Authentication auth, NewMessage m, List<MultipartFile> files) {
        List<VoiceParts.Piece> pieces = parts.read(files);
        Kept kept = keep(auth, access.me(auth), m, pieces, 0, pieces.stream().map(VoiceParts.Piece::sha256).toList());
        // The id of a message that this person may not hear is not said.
        return kept.already() && !access.yes("select hydra_sees_message(?, ?)", kept.id(), access.me(auth).getId()) ? new Kept(null, true) : kept;
    }

    /** coming: how many files a phone sends after it. prints: of every sound, here or coming; one that is empty is a photo. The answer always says the id. */
    Kept keep(Authentication auth, AppUser me, NewMessage m, List<VoiceParts.Piece> pieces, int coming, List<String> prints) {
        if (m == null || m.id() == null) throw new BadRequestException("ENTRY_ID_REQUIRED", "Le message n'a pas d'identifiant.");
        // One at a time per chantier: the same id or the same sound sent twice at the same moment is one message.
        jdbc.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 166))", "site_message:" + m.projectId());
        List<UUID> before = jdbc.queryForList("select added_by from site_message where id = ?", UUID.class, m.id());
        if (!before.isEmpty()) {
            if (!before.getFirst().equals(me.getId())) throw new BusinessRuleException("ENTRY_ID_USED", "Cet identifiant est déjà utilisé.");
            return new Kept(m.id(), false);
        }
        access.requireSends(me, m.projectId());
        boolean said = "SAID".equals(m.source());
        if (!said && !"WHATSAPP".equals(m.source()) && !"CALL".equals(m.source())) throw new BadRequestException("SOURCE_UNKNOWN", "Dites d'où vient le message.");
        if (m.kind() != null && !KINDS.contains(m.kind())) throw new BadRequestException("KIND_UNKNOWN", "Ce type de message n'existe pas.");
        UUID sender = said ? me.getId() : m.senderId();
        String name = said ? null : VoiceParts.words(m.senderName(), 120);
        if (!said) requireSender(me, m.projectId(), m.senderId(), m.partyId(), name);
        String note = VoiceParts.words(m.note(), 2000);
        if (pieces.isEmpty() && coming == 0 && note == null) {
            throw new BadRequestException("MESSAGE_EMPTY", "CALL".equals(m.source()) ? "Écrivez en une ligne ce que la personne a demandé." : "Il manque la voix, une photo ou un mot.");
        }
        UUID known = prints.size() < pieces.size() + coming ? null : known(me, m.projectId(), prints);
        if (known != null) return new Kept(known, true);

        Instant now = Instant.now(), at = m.saidAt() == null || m.saidAt().isAfter(now) ? now : m.saidAt();
        if (at.isBefore(now.minus(366, ChronoUnit.DAYS))) throw new BadRequestException("SAID_AT", "Cette date est trop ancienne : vérifiez l'année.");
        String how = said || coming > 0 && m.saidHow() == null ? "PHONE" : "FILE".equals(m.saidHow()) ? "FILE" : "PERSON";
        boolean urgent = Boolean.TRUE.equals(m.urgent()) || "DANGER".equals(m.kind());
        jdbc.update("""
                insert into site_message (id, org_id, project_id, source, sender_id, party_id, sender_name, kind, urgent, said_at, said_how, added_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, m.id(), me.getOrgId(), m.projectId(), m.source(), sender, said ? null : m.partyId(), name, m.kind(), urgent, Timestamp.from(at), how, me.getId());
        parts.add(auth, me, m.id(), m.projectId(), "IN", note, pieces);
        audit.log("VOICE_RECEIVED", "site_message", m.id(), "{\"source\":\"" + m.source() + "\",\"urgent\":" + urgent + "}");
        return new Kept(m.id(), false);
    }

    /** One of the three, or the name of a person of a subcontractor. */
    void requireSender(AppUser me, UUID project, UUID sender, UUID party, String name) {
        if (sender != null ? party != null || name != null : party == null && name == null) throw new BadRequestException("SENDER_REQUIRED", "Dites qui a parlé.");
        if (name != null && name.length() < 2) throw new BadRequestException("SENDER_REQUIRED", "Dites qui a parlé.");
        if (sender != null && !access.yes("select exists (select 1 from app_user where id = ? and org_id = ? and is_active)", sender, me.getOrgId())) {
            throw new BadRequestException("SENDER_UNKNOWN", "Cette personne n'a plus de compte : écrivez son nom.");
        }
        if (party != null && !access.yes("select exists (select 1 from sub_contract where org_id = ? and project_id = ? and party_id = ? and archived_at is null)", me.getOrgId(), project, party)) {
            throw new BadRequestException("TEAM_UNKNOWN", "Ce sous-traitant n'a pas de contrat sur ce chantier.");
        }
    }

    /** VM-12, DT-6: also when the sound is still on the phone that announced it. A message with something new in it is a new message, even when one of its sounds is known. */
    private UUID known(AppUser me, UUID project, List<String> prints) {
        UUID first = null;
        for (String print : prints) {
            if (print == null) return null;
            List<UUID> found = jdbc.queryForList("""
                    select m.id from site_message m where m.org_id = ? and m.project_id = ?
                       and (exists (select 1 from site_message_part x where x.message_id = m.id and x.sha256 = ?) or exists (select 1 from site_message_phone h where h.message_id = m.id and ? = any (h.prints)))
                     order by m.created_at, m.id limit 1
                    """, UUID.class, me.getOrgId(), project, print, print);
            if (found.isEmpty()) return null;
            if (first == null) first = found.getFirst();
        }
        return first;
    }
}
