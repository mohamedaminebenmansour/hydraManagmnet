package tn.hydra.warning;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.field.SiteEntryQuery;
import tn.hydra.guard.Control;
import tn.hydra.user.AppUser;

import java.util.UUID;

/** T385 (trois-alertes.md WA6, WA7): « Pas utile » hides one warning for this person, as long as the fact behind it is the same, and is counted. « Annuler » brings it back. */
@Service
public class WarningWords {

    public record Said(Control kind, UUID projectId, UUID subjectId, String mark) {}

    private final JdbcTemplate jdbc;
    private final SiteEntryQuery people;
    private final WarningQuery warnings;

    public WarningWords(JdbcTemplate jdbc, SiteEntryQuery people, WarningQuery warnings) {
        this.jdbc = jdbc;
        this.people = people;
        this.warnings = warnings;
    }

    /** Only one of the three this person reads now: what is kept is what HYDRA said, never what the page sends. */
    @Transactional
    public void useless(Authentication auth, Said s) {
        AppUser me = people.me(auth);
        String key = key(s);
        WarningQuery.Warning w = warnings.page(auth).items().stream().filter(x -> WarningQuery.key(x.kind(), x.projectId(), x.subjectId(), x.mark()).equals(key)).findFirst().orElse(null);
        if (w == null) {
            if (back(me, s, false)) return;       // pressed twice: already done
            throw new ResourceNotFoundException("WARNING_GONE", "Cette alerte n'est plus d'actualité.");
        }
        jdbc.update("insert into warning_word (org_id, project_id, person_id, kind, subject_id, mark, reason) values (?, ?, ?, ?, ?, ?, ?) on conflict (person_id, kind, project_id, subject_id, mark) where taken_back_at is null do nothing",
                me.getOrgId(), w.projectId(), me.getId(), w.kind().name(), w.subjectId(), w.mark(), w.what() + " : " + w.reason());
    }

    @Transactional
    public void takeBack(Authentication auth, Said s) {
        key(s);
        if (!back(people.me(auth), s, true)) throw new ResourceNotFoundException("WARNING_GONE", "Cette alerte n'est plus d'actualité.");
    }

    private boolean back(AppUser me, Said s, boolean now) {
        Object[] args = {me.getOrgId(), me.getId(), s.kind().name(), s.projectId(), s.subjectId(), s.mark()};
        String where = " where org_id = ? and person_id = ? and kind = ? and project_id = ? and subject_id = ? and mark = ? and taken_back_at is null";
        return now ? jdbc.update("update warning_word set taken_back_at = now()" + where, args) > 0 : Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from warning_word" + where + ")", Boolean.class, args));
    }

    private static String key(Said s) {
        if (s.kind() == null || s.projectId() == null || s.subjectId() == null || s.mark() == null) throw new BadRequestException("WARNING_INCOMPLETE", "Ouvrez l'alerte avant d'y répondre.");
        return WarningQuery.key(s.kind(), s.projectId(), s.subjectId(), s.mark());
    }
}
