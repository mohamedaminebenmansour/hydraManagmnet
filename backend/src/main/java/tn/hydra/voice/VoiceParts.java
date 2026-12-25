package tn.hydra.voice;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.answer.AnswerVoice;
import tn.hydra.answer.SoundStore;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.BadRequestException;
import tn.hydra.user.AppUser;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** T176: what a message is made of. A sound is known by its first bytes, never by its name: WhatsApp gives .opus, .ogg or .m4a, a computer renames it. */
@Component
class VoiceParts {

    /** Read and checked before anything is written. photo: null when it is a sound. */
    record Piece(byte[] sound, String type, String sha256, MultipartFile photo) {}

    static final int MAX_FILES = 10;

    private final JdbcTemplate jdbc;
    private final PaperFiles papers;
    private final SoundStore store;

    VoiceParts(JdbcTemplate jdbc, PaperFiles papers, SoundStore store) {
        this.jdbc = jdbc;
        this.papers = papers;
        this.store = store;
    }

    List<Piece> read(List<MultipartFile> files) {
        List<Piece> out = new ArrayList<>();
        if (files == null) return out;
        if (files.size() > MAX_FILES) throw new BadRequestException("TOO_MANY_FILES", MAX_FILES + " fichiers au plus dans un message.");
        for (MultipartFile f : files) {
            if (f.isEmpty()) throw new BadRequestException("FILE_REQUIRED", "Un des fichiers est vide.");
            byte[] head = head(f);
            String type = AnswerVoice.soundType(head);
            if (type != null) {
                if (f.getSize() > AnswerVoice.MAX_BYTES) throw new BadRequestException("VOICE_TOO_LONG", "Un des messages vocaux dépasse 2 Mo. Demandez-le en plusieurs morceaux.");
                byte[] all = bytes(f);
                out.add(new Piece(all, type, SoundStore.sha256(all), null));
            } else if (f.getContentType() != null && f.getContentType().startsWith("image/")) {
                out.add(new Piece(null, null, null, f));
            } else {
                throw new BadRequestException("VOICE_TYPE", "« " + name(f) + " » n'est ni un message vocal ni une photo.");
            }
        }
        return out;
    }

    /** way: IN what the site says, ASK a question of the office, ANSWER its answer. */
    void add(Authentication auth, AppUser me, UUID message, UUID project, String way, String words, List<Piece> pieces) { add(auth, me, message, project, way, words, pieces, null, null); }

    /** id, sending: of the one file that a phone sends (T183). */
    void add(Authentication auth, AppUser me, UUID message, UUID project, String way, String words, List<Piece> pieces, UUID id, UUID sending) {
        int next = jdbc.queryForObject("select coalesce(max(position), 0) + 1 from site_message_part where message_id = ?", Integer.class, message);
        if (words != null) {
            jdbc.update("insert into site_message_part (org_id, message_id, position, way, words, created_by) values (?, ?, ?, ?, ?, ?)", me.getOrgId(), message, next++, way, words, me.getId());
        }
        for (Piece p : pieces) {
            UUID document = p.photo() == null ? null : papers.keep(auth, project, "03_EXEC.PHOTOS", "Message du chantier", DocType.PHOTO, p.photo());
            UUID part = id == null ? UUID.randomUUID() : id;
            String key = p.sound() == null ? null : store.put(me.getOrgId(), part, p.sound(), p.type(), p.sha256());
            jdbc.update("insert into site_message_part (id, phone_entry_id, org_id, message_id, position, way, content_type, content, storage_key, size_bytes, sha256, document_id, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                    part, sending, me.getOrgId(), message, next++, way, p.type(), key == null ? p.sound() : null, key, p.sound() == null ? null : p.sound().length, p.sha256(), document, me.getId());
        }
    }

    static String words(String text, int most) {
        if (text == null || text.isBlank()) return null;
        if (text.trim().length() > most) throw new BadRequestException("WORDS_TOO_LONG", most + " lettres au plus.");
        return text.trim();
    }

    private static byte[] head(MultipartFile f) {
        try (var in = f.getInputStream()) { return in.readNBytes(16); } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    private static byte[] bytes(MultipartFile f) {
        try { return f.getBytes(); } catch (IOException e) { throw new UncheckedIOException(e); }
    }

    private static String name(MultipartFile f) {
        String n = f.getOriginalFilename();
        return n == null || n.isBlank() ? "Ce fichier" : n.length() > 60 ? n.substring(0, 60) + "…" : n;
    }
}
