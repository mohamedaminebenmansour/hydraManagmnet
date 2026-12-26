package tn.hydra.answer;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/** T141 (RF2): the voice of the office in a refusal, for a person who does not read. HYDRA keeps it and plays it; it never listens to it (D160). */
@Service
public class AnswerVoice {

    public record Sound(String contentType, byte[] content) {}

    /** One minute of speech of a browser is under 500 KB. */
    public static final int MAX_BYTES = 2 * 1024 * 1024;

    private final JdbcTemplate jdbc;

    public AnswerVoice(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** Inside the transaction of the refusal: both are kept, or none. target: the entry or the request of money. */
    @Transactional
    public void keep(AppUser me, UUID target, Refusal r) {
        if (r.voice() == null || r.voice().length == 0) return;
        if (r.voice().length > MAX_BYTES) throw new BadRequestException("VOICE_TOO_LONG", "Le message vocal est trop long. Une minute au plus.");
        jdbc.update("insert into answer_voice (id, org_id, content_type, content, created_by) values (?, ?, ?, ?, ?)", target, me.getOrgId(), type(r.voice()), r.voice(), me.getId());
    }

    /** Only for a caller who has checked that this person sees the entry or the request. */
    @Transactional(readOnly = true)
    public Sound read(UUID org, UUID target) {
        Sound s = jdbc.query("select content_type, content from answer_voice where id = ? and org_id = ?", (rs, i) -> new Sound(rs.getString(1), rs.getBytes(2)), target, org)
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("VOICE_NOT_FOUND", "Message vocal introuvable."));
        if (s.content() == null) throw new BusinessRuleException("SOUND_ERASED", "Ce son a été supprimé, après le délai choisi par l'entreprise. Il ne revient pas.");
        return s;
    }

    private static String type(byte[] b) {
        String t = soundType(b);
        if (t == null) throw new BadRequestException("VOICE_TYPE", "Ce fichier n'est pas un message vocal.");
        return t;
    }

    /** The first bytes say what it is, never its name: the browsers and WhatsApp record in one of these three. Null: not a sound. */
    public static String soundType(byte[] b) {
        if (b.length > 12 && "ftyp".equals(new String(b, 4, 4, StandardCharsets.US_ASCII))) return "audio/mp4";
        if (b.length > 4 && (b[0] & 0xFF) == 0x1A && (b[1] & 0xFF) == 0x45 && (b[2] & 0xFF) == 0xDF && (b[3] & 0xFF) == 0xA3) return "audio/webm";
        if (b.length > 4 && "OggS".equals(new String(b, 0, 4, StandardCharsets.US_ASCII))) return "audio/ogg";
        return null;
    }
}
