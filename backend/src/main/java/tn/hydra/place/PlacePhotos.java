package tn.hydra.place;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.document.service.FileStorage;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.field.SiteEntryFiles;
import tn.hydra.user.AppUser;

import java.util.Set;
import java.util.UUID;

/** The photo that goes with « on est arrivé ici » or with a step of a piece: kept in the photos of the chantier, read by who sees the chantier. */
@Service
public class PlacePhotos {

    private static final Set<String> KINDS = Set.of("image/jpeg", "image/png", "image/webp");
    private static final long MAX_BYTES = 5L * 1024 * 1024;

    private final JdbcTemplate jdbc;
    private final SiteEntryFiles store;
    private final FileStorage storage;

    public PlacePhotos(JdbcTemplate jdbc, SiteEntryFiles store, FileStorage storage) {
        this.jdbc = jdbc;
        this.store = store;
        this.storage = storage;
    }

    /** Null: no photo. The caller has checked who writes on this chantier. */
    UUID keep(Authentication auth, UUID site, String title, MultipartFile f) {
        if (f == null || f.isEmpty()) return null;
        if (f.getContentType() == null || !KINDS.contains(f.getContentType())) throw new BadRequestException("INVALID_PHOTO_TYPE", "La photo est un fichier JPEG, PNG ou WebP.");
        if (f.getSize() > MAX_BYTES) throw new BadRequestException("PHOTO_TOO_LARGE", "Photo trop lourde (5 Mo au maximum).");
        return store.keep(auth, site, "03_EXEC.PHOTOS", title, DocType.PHOTO, null, f).documentId();
    }

    @Transactional(readOnly = true)
    public DownloadFile read(AppUser me, UUID documentId) {
        return jdbc.query("""
                select r.storage_key, r.file_name from (select s.document_id, s.project_id from lin_seen s where s.org_id = ? and s.document_id = ?
                    union all select t.document_id, p.project_id from pce_step t join pce_piece i on i.id = t.piece_id join pce_plan p on p.id = i.plan_id where t.org_id = ? and t.document_id = ?
                    union all select g.paper_id, s.project_id from lin_ground g join lin_seen s on s.id = g.seen_id where g.org_id = ? and g.paper_id = ?) x
                  join document_revision r on r.document_id = x.document_id where hydra_sees_project(x.project_id, ?, 'SITE_DAY_READ') order by r.id limit 1
                """, (rs, i) -> new DownloadFile(storage.loadAsResource(rs.getString(1)), rs.getString(2)), me.getOrgId(), documentId, me.getOrgId(), documentId, me.getOrgId(), documentId, me.getId())
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("PHOTO_NOT_FOUND", "Photo introuvable."));
    }

    /** T259: the photo of the step, or the one of the entry of the phone that said it. */
    static String url(UUID documentId, UUID mediaId) { return documentId != null || mediaId == null ? url(documentId) : "/api/site-days/photos/" + mediaId; }

    static String url(UUID documentId) { return documentId == null ? null : "/api/places/photos/" + documentId; }
}
