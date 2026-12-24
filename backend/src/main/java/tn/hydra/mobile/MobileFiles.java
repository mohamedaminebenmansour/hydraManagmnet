package tn.hydra.mobile;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.field.SiteEntryFiles;

import java.util.Map;
import java.util.UUID;

/** T129 (SV4): one file of an entry already received. Sent twice = one; two sendings at the same moment wait for each other. */
@Service
public class MobileFiles {

    private final JdbcTemplate jdbc;
    private final SiteEntryFiles entries;
    private final MobileProblems problems;

    public MobileFiles(JdbcTemplate jdbc, SiteEntryFiles entries, MobileProblems problems) {
        this.jdbc = jdbc;
        this.entries = entries;
        this.problems = problems;
    }

    @Transactional
    public boolean receive(Authentication auth, UUID entryId, UUID mediaId, PhoneFile f) {
        jdbc.query("select pg_advisory_xact_lock(hashtextextended(?, 0))", rs -> null, "mobile_files:" + entryId);
        Map<String, Object> to = jdbc.queryForList("""
                select 'ENTRY' as target, e.files_expected, (select count(*) from site_media m where m.entry_id = e.id and m.id <> ?) as others
                  from site_entry e join app_user u on u.id = e.author_id where e.id = ? and u.email = ?
                union all
                select 'PROBLEM', s.files_expected, (select count(*) from site_problem_media m where m.problem_id = s.id and m.id <> ?)
                  from site_problem s join app_user u on u.id = s.author_id where s.id = ? and u.email = ?
                """, mediaId, entryId, auth.getName(), mediaId, entryId, auth.getName()).stream().findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("ENTRY_NOT_FOUND", "La saisie de ce fichier n'est pas encore arrivée."));
        if (((Number) to.get("others")).intValue() >= ((Number) to.get("files_expected")).intValue()) {
            throw new BusinessRuleException("TOO_MANY_PHOTOS", "Cette saisie a déjà tous ses fichiers.");
        }
        return "ENTRY".equals(to.get("target")) ? entries.receive(auth, entryId, mediaId, f.voice(), f)
                : problems.receiveFile(auth, entryId, mediaId, f.voice(), f);
    }
}
