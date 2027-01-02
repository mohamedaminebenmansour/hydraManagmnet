package tn.hydra.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Per-folder ACL (table folder_access, V15).
 *
 * Effective access is the OR of:
 *   1. a direct user grant   (folder_access.user_id = me)
 *   2. a company-role grant  (folder_access.role_code in my role codes)
 *   3. bypass: org OWNER     (app_user.is_owner)
 *   4. bypass: project ADMIN (project_member.project_role = 'ADMIN')
 * A folder never opens wider than its chantier: a door that gives or takes a paper asks {@link #assertAccess} or
 * {@link #mayOpen}, which first ask who sees the chantier (hydra_sees_project, D133).
 *
 * Inheritance (V46): a folder with no folder_access rows of its own uses the
 * rows of its nearest ancestor. Template sub-folders get no rows (they inherit);
 * folders that already have rows keep them.
 *
 * The default matrix is seeded when folders are created (ProjectService
 * calls seedDefaults after cloneTemplates) and backfilled by V15 for
 * folders that already existed.
 */
@Service
public class FolderAccessService {

    public enum FolderAction { READ, UPLOAD, DOWNLOAD, APPROVE, DELETE }

    /** One matrix row: which company role gets which flags on which folder code prefix. */
    public record MatrixRow(String prefix, String roleCode, boolean read, boolean upload,
                            boolean download, boolean approve, boolean delete) {}

    /**
     * Default grants per folder code prefix ('01'..'08', also matches legacy
     * '01 ADMIN' / '07_INT' codes). KEEP IN SYNC with the V15 and V78 backfills.
     * A whole code (« 02_TECH.BORDEREAUX ») is a sub-folder with its own rights. The company may choose others: {@link FolderDefaults}.
     */
    public static final List<MatrixRow> MATRIX = List.of(
            // 01_ADMIN
            new MatrixRow("01", "OWNER",         true, true,  true, true,  true),
            new MatrixRow("01", "DIRECTION",     true, false, true, false, false),
            new MatrixRow("01", "CHEF_PROJET",   true, false, true, false, false),
            new MatrixRow("01", "DOC_CTRL",      true, true,  true, false, true),
            new MatrixRow("01", "BUREAU",        true, true,  true, false, false),
            // 02_TECH
            new MatrixRow("02", "OWNER",         true, true,  true, true,  true),
            new MatrixRow("02", "CHEF_PROJET",   true, true,  true, true,  true),
            new MatrixRow("02", "INGENIEUR",     true, true,  true, false, false),
            new MatrixRow("02", "CONDUCTEUR",    true, true,  true, false, false),
            new MatrixRow("02", "QA",            true, false, true, true,  false),
            new MatrixRow("02", "DOC_CTRL",      true, true,  true, false, true),
            new MatrixRow("02", "METREUR",       true, true,  true, false, false),
            // The prices of the client: who works in 02 and holds CLIENT_PRICE_READ (V131)
            new MatrixRow(FolderDefaults.PRICES, "OWNER",       true, true,  true, true,  true),
            new MatrixRow(FolderDefaults.PRICES, "CHEF_PROJET", true, true,  true, true,  true),
            new MatrixRow(FolderDefaults.PRICES, "CONDUCTEUR",  true, true,  true, false, false),
            new MatrixRow(FolderDefaults.PRICES, "METREUR",     true, true,  true, false, false),
            // 03_EXEC
            new MatrixRow("03", "OWNER",         true, true,  true, true,  true),
            new MatrixRow("03", "CHEF_PROJET",   true, true,  true, false, false),
            new MatrixRow("03", "CONDUCTEUR",    true, true,  true, false, false),
            new MatrixRow("03", "CHEF_CHANTIER", true, true,  true, false, false),
            new MatrixRow("03", "INGENIEUR",     true, true,  true, false, false),
            new MatrixRow("03", "BUREAU",        true, true,  true, false, false),
            new MatrixRow("03", "METREUR",       true, true,  true, false, false),
            new MatrixRow("03", "MAGASIN",       true, true,  true, false, false),
            // 04_QUAL
            new MatrixRow("04", "OWNER",         true, true,  true, true,  true),
            new MatrixRow("04", "CHEF_PROJET",   true, true,  true, true,  true),
            new MatrixRow("04", "QA",            true, true,  true, true,  false),
            new MatrixRow("04", "DOC_CTRL",      true, true,  true, false, true),
            // 05_ACHAT
            new MatrixRow("05", "OWNER",         true, true,  true, true,  true),
            new MatrixRow("05", "ACHAT",         true, true,  true, false, false),
            new MatrixRow("05", "FINANCE",       true, false, true, false, false),
            new MatrixRow("05", "CHEF_PROJET",   true, true,  true, false, false),
            new MatrixRow("05", "COMPTABLE_EXT", true, false, true, false, false),
            // 06_FIN — never CONDUCTEUR / CHEF_CHANTIER / SOUS_TRAITANT
            new MatrixRow("06", "OWNER",         true, true,  true, true,  true),
            new MatrixRow("06", "FINANCE",       true, false, true, false, false),
            new MatrixRow("06", "DIRECTION",     true, false, true, false, false),
            new MatrixRow("06", "COMPTABLE_EXT", true, false, true, false, false),
            // 07_HSE (prefix also matches legacy '07_INT')
            new MatrixRow("07", "OWNER",         true, true,  true, true,  true),
            new MatrixRow("07", "HSE",           true, true,  true, false, false),
            new MatrixRow("07", "CHEF_PROJET",   true, true,  true, false, false),
            new MatrixRow("07", "CONDUCTEUR",    true, true,  true, false, false),
            new MatrixRow("07", "CHEF_CHANTIER", true, true,  true, false, false),
            // 08_SST (V78)
            new MatrixRow("08", "OWNER",         true, true,  true, true,  true),
            new MatrixRow("08", "HSE",           true, true,  true, false, false),
            new MatrixRow("08", "CHEF_PROJET",   true, true,  true, false, false),
            new MatrixRow("08", "CONDUCTEUR",    true, true,  true, false, false));

    /** Roles that must never see the Finance folder — hard server-side rule. */
    private static final Set<String> FINANCE_FOLDER_FORBIDDEN = Set.of("SOUS_TRAITANT");

    // ── API DTOs ──────────────────────────────────────────────────────────
    public record GrantRequest(UUID userId, String roleCode,
                               boolean canRead, boolean canUpload, boolean canDownload,
                               boolean canApprove, boolean canDelete) {}

    public record AccessResponse(UUID id, UUID folderId, String roleCode, UUID userId,
                                 String userLabel, boolean canRead, boolean canUpload,
                                 boolean canDownload, boolean canApprove, boolean canDelete,
                                 Instant createdAt) {}

    private record FolderTarget(UUID id, UUID projectId, String code) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final EventLogService audit;
    private final FolderDefaults defaults;

    public FolderAccessService(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit, FolderDefaults defaults) {
        this.jdbc = jdbc; this.users = users; this.audit = audit; this.defaults = defaults;
    }


    // ══════════════════ ENFORCEMENT ══════════════════

    /** The chantier first, then the rights written on the folder: the question of every door that gives a paper. */
    public boolean mayOpen(UUID userId, UUID folderId, FolderAction action) {
        return sees(userId, folderTarget(folderId).projectId(), "DOCUMENT_READ") && canAccessFolder(userId, folderId, action);
    }

    /** For a list of papers: a chantier the person does not see does not exist for them. */
    public void assertSeesChantier(UUID userId, UUID projectId) {
        if (!sees(userId, projectId, "DOCUMENT_READ")) throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable");
    }

    private boolean sees(UUID userId, UUID projectId, String permission) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select hydra_sees_project(?, ?, ?)", Boolean.class, projectId, userId, permission));
    }

    /** Only the rights written on the folder, without the chantier: a door asks {@link #mayOpen}. */
    public boolean canAccessFolder(UUID userId, UUID folderId, FolderAction action) {
        FolderTarget folder = folderTarget(folderId);
        if (isOwner(userId)) return true;
        if (isProjectAdmin(folder.projectId(), userId)) return true;
        ensureSeeded(folder.projectId());
        Boolean ok = jdbc.query("""
                select coalesce(bool_or(can_read), false),
                       coalesce(bool_or(can_upload), false),
                       coalesce(bool_or(can_download), false),
                       coalesce(bool_or(can_approve), false),
                       coalesce(bool_or(can_delete), false)
                from folder_access
                where folder_id = ?
                  and (user_id = ? or role_code in (
                        select r.code from user_role ur
                        join role r on r.id = ur.role_id
                        where ur.user_id = ?))
                """, rs -> {
                    if (!rs.next()) return false;
                    return switch (action) {
                        case READ -> rs.getBoolean(1);
                        case UPLOAD -> rs.getBoolean(2);
                        case DOWNLOAD -> rs.getBoolean(3);
                        case APPROVE -> rs.getBoolean(4);
                        case DELETE -> rs.getBoolean(5);
                    };
                }, aclFolderId(folderId), userId, userId);
        return Boolean.TRUE.equals(ok) || also(userId, folderId, action);
    }

    /** {@link FolderDefaults#ALSO}, as rows. up: may add. */
    private static final String ALSO = "(values " + FolderDefaults.ALSO.stream().map(m -> "('" + m.prefix() + "', '" + m.roleCode() + "', " + m.upload() + ")")
            .collect(java.util.stream.Collectors.joining(", ")) + ") as also(code, role_code, up)";
    /** The sub-folders met on the way up that have no rows of their own, with who also opens them. Arguments: the user. */
    private static final String ALSO_OPENS = """
              join doc_folder x on x.id = u.cur_id join project xp on xp.id = x.project_id join organization o on o.id = xp.org_id and o.folder_edition >= 2
              join %s on also.code = x.code
             where not exists (select 1 from folder_access fa where fa.folder_id = u.cur_id)
               and also.role_code in (select r.code from user_role ur join role r on r.id = ur.role_id where ur.user_id = ?)
            """.formatted(ALSO);

    /** T303: a sub-folder that follows its main folder may open to one more role. */
    private boolean also(UUID userId, UUID folderId, FolderAction action) {
        if (action == FolderAction.APPROVE || action == FolderAction.DELETE) return false;
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                with recursive up(cur_id, parent_id, depth) as (
                    select id, parent_id, 0 from doc_folder where id = ?
                  union all
                    select p.id, p.parent_id, u.depth + 1 from up u join doc_folder p on p.id = u.parent_id
                     where u.depth < 10 and not exists (select 1 from folder_access fa where fa.folder_id = u.cur_id)
                )
                select coalesce(bool_or(also.up or not ?), false) from up u
                """ + ALSO_OPENS, Boolean.class, folderId, action == FolderAction.UPLOAD, userId));
    }

    /**
     * Inheritance (V46): the folder whose rows decide access — the folder itself when it
     * has folder_access rows, else its nearest ancestor that has some (else the folder,
     * which then grants nothing). Sub-folders created from the template have no rows.
     */
    private UUID aclFolderId(UUID folderId) {
        return jdbc.queryForList("""
                with recursive up(cur_id, parent_id, depth) as (
                    select id, parent_id, 0 from doc_folder where id = ?
                  union all
                    select p.id, p.parent_id, u.depth + 1
                    from up u join doc_folder p on p.id = u.parent_id
                    where u.depth < 10
                      and not exists (select 1 from folder_access fa where fa.folder_id = u.cur_id)
                )
                select cur_id from up order by depth desc limit 1
                """, UUID.class, folderId).stream().findFirst().orElse(folderId);
    }

    /**
     * Hard assertion used by document services. READ denial hides the folder
     * (404 FOLDER_NOT_FOUND, no existence leak); other actions -> 403.
     */
    public void assertAccess(UUID userId, UUID folderId, FolderAction action) {
        if (mayOpen(userId, folderId, action)) return;
        if (action == FolderAction.READ)
            throw new ResourceNotFoundException("FOLDER_NOT_FOUND", "Dossier introuvable");
        throw new org.springframework.security.access.AccessDeniedException(
                "Accès refusé au dossier (" + action + ")");
    }

    /**
     * Folder ids of the project the user can at least READ (a folder without rows of
     * its own counts with its nearest ancestor's rows, see aclFolderId).
     * Returns null = "no filter" (org owner or project ADMIN sees everything);
     * empty set = sees nothing (list endpoints must return empty).
     */
    public java.util.Set<UUID> readableFolderIds(AppUser me, UUID projectId) {
        if (Boolean.TRUE.equals(me.getIsOwner())) return null;
        if (projectId != null && isProjectAdmin(projectId, me.getId())) return null;
        return jdbc.queryForList("""
                with recursive up(folder_id, cur_id, parent_id, depth) as (
                    select f.id, f.id, f.parent_id, 0
                    from doc_folder f join project p on p.id = f.project_id
                    where p.org_id = ? and (?::uuid is null or f.project_id = ?)
                  union all
                    select u.folder_id, d.id, d.parent_id, u.depth + 1
                    from up u join doc_folder d on d.id = u.parent_id
                    where u.depth < 10
                      and not exists (select 1 from folder_access fa where fa.folder_id = u.cur_id)
                ), eff as (
                    select distinct on (folder_id) folder_id, cur_id as acl_id
                    from up order by folder_id, depth desc
                )
                select distinct e.folder_id
                from eff e
                join folder_access fa on fa.folder_id = e.acl_id
                where fa.can_read and (fa.user_id = ? or fa.role_code in (
                        select r.code from user_role ur
                        join role r on r.id = ur.role_id
                        where ur.user_id = ?))
                union
                select u.folder_id from up u
                """ + ALSO_OPENS, UUID.class, me.getOrgId(), projectId, projectId, me.getId(), me.getId(), me.getId())
                .stream().collect(java.util.stream.Collectors.toSet());
    }

    // ══════════════════ SEEDING (idempotent) ══════════════════

    /**
     * Inserts the default matrix rows for every folder of the project that has
     * no folder_access rows yet. REQUIRES_NEW so it also works when called
     * lazily from readOnly transactions (e.g. during a document read).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int seedDefaults(UUID projectId) {
        return seedNow(projectId);
    }

    /** The same in the transaction of the caller: for a folder that was just created in it. */
    @Transactional
    public int seedNow(UUID projectId) {
        int inserted = defaults.seed(projectId);
        if (inserted > 0)
            audit.log("FOLDER_ACCESS_SEEDED", "project", projectId, "{\"grants\":" + inserted + "}");
        return inserted;
    }

    /** May this person open the document? False when it does not exist. */
    public boolean canReadDocument(Authentication auth, UUID documentId) {
        AppUser me = requireUser(auth);
        return jdbc.queryForList("select folder_id from document where id = ? and deleted_at is null", UUID.class, documentId)
                .stream().findFirst().map(f -> mayOpen(me.getId(), f, FolderAction.READ)).orElse(false);
    }

    /** T458: a paper is tied to an order, an invoice, a delivery, a move or a decision by who may open it, or by who filed it. */
    public void assertMayTie(UUID userId, UUID documentId) {
        List<Map<String, Object>> rows = jdbc.queryForList("select folder_id, created_by from document where id = ? and deleted_at is null", documentId);
        if (!rows.isEmpty() && (userId.equals(rows.getFirst().get("created_by")) || mayOpen(userId, (UUID) rows.getFirst().get("folder_id"), FolderAction.READ))) return;
        throw new ResourceNotFoundException("DOCUMENT_NOT_FOUND", "Document introuvable, ou vous ne pouvez pas l'ouvrir.");
    }

    // ══════════════════ ACL MANAGEMENT ══════════════════

    public List<AccessResponse> list(Authentication auth, UUID projectId, UUID folderId) {
        AppUser me = requireUser(auth);
        assertFolderInProject(projectId, folderId);
        assertCanManage(me, projectId);
        return jdbc.queryForList("""
                select fa.id, fa.folder_id, fa.role_code, fa.user_id, u.full_name, u.email,
                       fa.can_read, fa.can_upload, fa.can_download, fa.can_approve,
                       fa.can_delete, fa.created_at
                from folder_access fa
                left join app_user u on u.id = fa.user_id
                where fa.folder_id = ?
                order by fa.role_code nulls last, u.full_name
                """, folderId).stream().map(FolderAccessService::toAccessResponse).toList();
    }

    @Transactional
    public AccessResponse grant(Authentication auth, UUID projectId, UUID folderId, GrantRequest body) {
        AppUser me = requireUser(auth);
        FolderTarget folder = assertFolderInProject(projectId, folderId);
        assertCanManage(me, projectId);

        boolean hasRole = body.roleCode() != null && !body.roleCode().isBlank();
        boolean hasUser = body.userId() != null;
        if (hasRole == hasUser) // both or none
            throw new BadRequestException("INVALID_TARGET", "Fournissez roleCode ou userId (exclusivement)");

        if (hasRole) {
            String code = body.roleCode().trim();
            // hard rule first (before any DB lookup): never grant on a Finance folder
            refuseFinanceFolder(code, folder.code());
            Integer found = jdbc.queryForObject(
                    "select count(*) from role where code = ?", Integer.class, code);
            if (found == null || found == 0)
                throw new BadRequestException("ROLE_NOT_FOUND", "Rôle introuvable : " + code);
            jdbc.update("""
                    insert into folder_access (folder_id, role_code, can_read, can_upload,
                                               can_download, can_approve, can_delete, granted_by)
                    values (?, ?, ?, ?, ?, ?, ?, ?)
                    on conflict (folder_id, role_code) where role_code is not null
                    do update set can_read = excluded.can_read,
                                  can_upload = excluded.can_upload,
                                  can_download = excluded.can_download,
                                  can_approve = excluded.can_approve,
                                  can_delete = excluded.can_delete,
                                  granted_by = excluded.granted_by
                    """, folderId, code, body.canRead(), body.canUpload(),
                    body.canDownload(), body.canApprove(), body.canDelete(), me.getId());
            audit.log("FOLDER_ACCESS_GRANTED", "doc_folder", folderId,
                    "{\"roleCode\":\"" + code + "\"}");
            return findGrantByRole(folderId, code);
        }

        AppUser target = activeUserInOrg(body.userId(), me.getOrgId());
        jdbc.update("""
                insert into folder_access (folder_id, user_id, can_read, can_upload,
                                           can_download, can_approve, can_delete, granted_by)
                values (?, ?, ?, ?, ?, ?, ?, ?)
                on conflict (folder_id, user_id) where user_id is not null
                do update set can_read = excluded.can_read,
                              can_upload = excluded.can_upload,
                              can_download = excluded.can_download,
                              can_approve = excluded.can_approve,
                              can_delete = excluded.can_delete,
                              granted_by = excluded.granted_by
                """, folderId, target.getId(), body.canRead(), body.canUpload(),
                body.canDownload(), body.canApprove(), body.canDelete(), me.getId());
        audit.log("FOLDER_ACCESS_GRANTED", "doc_folder", folderId,
                "{\"userId\":\"" + target.getId() + "\"}");
        return findGrantByUser(folderId, target.getId());
    }

    @Transactional
    public void revoke(Authentication auth, UUID projectId, UUID folderId, UUID accessId) {
        AppUser me = requireUser(auth);
        assertFolderInProject(projectId, folderId);
        assertCanManage(me, projectId);
        int deleted = jdbc.update(
                "delete from folder_access where id = ? and folder_id = ?", accessId, folderId);
        if (deleted == 0)
            throw new ResourceNotFoundException("FOLDER_ACCESS_NOT_FOUND", "Accès introuvable");
        // A folder without any row takes the rights of its parent or the first ones again: nobody left means the gérant alone.
        jdbc.update("""
                insert into folder_access (folder_id, role_code, can_read, can_upload, can_download, can_approve, can_delete, granted_by)
                select ?, 'OWNER', true, true, true, true, true, ?
                 where not exists (select 1 from folder_access where folder_id = ?)
                """, folderId, me.getId(), folderId);
        audit.log("FOLDER_ACCESS_REVOKED", "doc_folder", folderId,
                "{\"accessId\":\"" + accessId + "\"}");
    }


    // ══════════════════ HELPERS ══════════════════

    static void refuseFinanceFolder(String roleCode, String folderCode) {
        if (FINANCE_FOLDER_FORBIDDEN.contains(roleCode) && folderCode != null && folderCode.startsWith("06"))
            throw new BadRequestException("FOLDER_ACCESS_FORBIDDEN",
                    "Accès refusé : ce rôle ne peut pas accéder au dossier Finance");
    }

    private AppUser requireUser(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow();
    }

    private FolderTarget folderTarget(UUID folderId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select id, project_id, code from doc_folder where id = ?", folderId);
        if (rows.isEmpty())
            throw new ResourceNotFoundException("FOLDER_NOT_FOUND", "Dossier introuvable");
        Map<String, Object> r = rows.get(0);
        return new FolderTarget((UUID) r.get("id"), (UUID) r.get("project_id"), (String) r.get("code"));
    }

    private FolderTarget assertFolderInProject(UUID projectId, UUID folderId) {
        FolderTarget t = folderTarget(folderId);
        if (!t.projectId().equals(projectId))
            throw new ResourceNotFoundException("FOLDER_NOT_FOUND", "Dossier introuvable");
        return t;
    }

    /** Owner, project ADMIN, or holder of PERM_FOLDER_MANAGE who sees the chantier may change ACLs. */
    private void assertCanManage(AppUser me, UUID projectId) {
        if (Boolean.TRUE.equals(me.getIsOwner())) return;
        if (isProjectAdmin(projectId, me.getId())) return;
        var auth = SecurityContextHolder.getContext().getAuthentication();
        boolean hasPerm = auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> "PERM_FOLDER_MANAGE".equals(a.getAuthority()));
        if (!hasPerm || !sees(me.getId(), projectId, "FOLDER_MANAGE"))
            throw new AccessDeniedException("Seul un administrateur peut modifier les accès du dossier");
    }

    private boolean isOwner(UUID userId) {
        Boolean ok = jdbc.query("select is_owner from app_user where id = ?",
                rs -> rs.next() && rs.getBoolean(1), userId);
        return Boolean.TRUE.equals(ok);
    }

    private boolean isProjectAdmin(UUID projectId, UUID userId) {
        Boolean ok = jdbc.query("""
                select project_role = 'ADMIN' from project_member
                where project_id = ? and user_id = ?
                """, rs -> rs.next() && "ADMIN".equals(rs.getString(1)), projectId, userId);
        return Boolean.TRUE.equals(ok);
    }

    private void ensureSeeded(UUID projectId) {
        Integer n = jdbc.queryForObject(
                "select count(*) from folder_access fa join doc_folder f on f.id = fa.folder_id " +
                        "where f.project_id = ?", Integer.class, projectId);
        if (n == null || n == 0) defaults.seedApart(projectId);
    }

    private AppUser activeUserInOrg(UUID userId, UUID orgId) {
        AppUser target = users.findById(userId)
                .orElseThrow(() -> new BusinessRuleException("USER_NOT_FOUND", "Utilisateur introuvable"));
        if (!orgId.equals(target.getOrgId()) || !Boolean.TRUE.equals(target.getIsActive()))
            throw new BusinessRuleException("USER_NOT_FOUND", "Utilisateur introuvable");
        return target;
    }

    private AccessResponse findGrantByRole(UUID folderId, String roleCode) {
        return jdbc.queryForList("""
                select fa.id, fa.folder_id, fa.role_code, fa.user_id, null as full_name,
                       null as email, fa.can_read, fa.can_upload, fa.can_download,
                       fa.can_approve, fa.can_delete, fa.created_at
                from folder_access fa where fa.folder_id = ? and fa.role_code = ?
                """, folderId, roleCode).stream()
                .map(FolderAccessService::toAccessResponse).findFirst().orElseThrow();
    }

    private AccessResponse findGrantByUser(UUID folderId, UUID userId) {
        return jdbc.queryForList("""
                select fa.id, fa.folder_id, fa.role_code, fa.user_id, u.full_name, u.email,
                       fa.can_read, fa.can_upload, fa.can_download,
                       fa.can_approve, fa.can_delete, fa.created_at
                from folder_access fa
                left join app_user u on u.id = fa.user_id
                where fa.folder_id = ? and fa.user_id = ?
                """, folderId, userId).stream()
                .map(FolderAccessService::toAccessResponse).findFirst().orElseThrow();
    }

    private static AccessResponse toAccessResponse(Map<String, Object> row) {
        String full = (String) row.get("full_name");
        String email = (String) row.get("email");
        String label = full != null ? full : email;
        Object created = row.get("created_at");
        Instant createdAt = created instanceof Timestamp ts ? ts.toInstant()
                : created instanceof Instant i ? i : null;
        return new AccessResponse(
                (UUID) row.get("id"),
                (UUID) row.get("folder_id"),
                (String) row.get("role_code"),
                (UUID) row.get("user_id"),
                label,
                Boolean.TRUE.equals(row.get("can_read")),
                Boolean.TRUE.equals(row.get("can_upload")),
                Boolean.TRUE.equals(row.get("can_download")),
                Boolean.TRUE.equals(row.get("can_approve")),
                Boolean.TRUE.equals(row.get("can_delete")),
                createdAt);
    }
}

