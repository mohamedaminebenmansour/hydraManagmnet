package tn.hydra.need;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.answer.AnswerVoice;
import tn.hydra.answer.Refusal;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;

import java.io.IOException;
import java.util.UUID;

/** T371: the photos and the voice of a request of the phone, sent after it, one by one. */
@Service
public class SiteRequestFiles {

    private record Asked(UUID project, String what) {}

    private final JdbcTemplate jdbc;
    private final SiteRequestQuery query;
    private final PaperFiles papers;
    private final AnswerVoice voices;

    public SiteRequestFiles(JdbcTemplate jdbc, SiteRequestQuery query, PaperFiles papers, AnswerVoice voices) {
        this.jdbc = jdbc;
        this.query = query;
        this.papers = papers;
        this.voices = voices;
    }

    /** False: this file is already here. Only who asked adds to a request. */
    @Transactional
    public boolean receive(Authentication auth, UUID request, UUID media, boolean voice, MultipartFile file) {
        AppUser me = query.me(auth);
        Asked a = jdbc.query("select project_id, what from site_request where id = ? and org_id = ? and asked_by = ?", (rs, i) -> new Asked(rs.getObject(1, UUID.class), rs.getString(2)), request, me.getOrgId(), me.getId())
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("ENTRY_NOT_FOUND", "La demande de ce fichier n'est pas encore arrivée."));
        if (voice) {
            if (!jdbc.queryForList("select 1 from answer_voice where id = ?", request).isEmpty()) return false;
            voices.keep(me, request, new Refusal(null, null, bytes(file)));
            return true;
        }
        if (!jdbc.queryForList("select 1 from site_request_photo where media_id = ? and org_id = ?", media, me.getOrgId()).isEmpty()) return false;
        UUID doc = papers.keep(auth, a.project(), "03_EXEC.PHOTOS", "Demande du chantier : " + a.what(), DocType.PHOTO, file);
        jdbc.update("insert into site_request_photo (document_id, request_id, org_id, media_id) values (?, ?, ?, ?)", doc, request, me.getOrgId(), media);
        return true;
    }


    private static byte[] bytes(MultipartFile file) {
        try { return file.getBytes(); } catch (IOException e) { throw new BadRequestException("VOICE_TYPE", "Ce fichier n'est pas un message vocal."); }
    }
}
