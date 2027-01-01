package tn.hydra.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.security.FolderAccessService.MatrixRow;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * T119 (D247, docs/modules/document/acces-dossiers.md): who opens which folder, for the whole company. The choice of the company
 * wins over the values of HYDRA ({@link FolderAccessService#MATRIX}); a sub-folder without either follows its main folder.
 */
@Service
public class FolderDefaults {

    /** The imported bordereau, with the prices of the client, is filed here. */
    public static final String PRICES = "02_TECH.BORDEREAUX";
    private static final String OWNER = "OWNER";

    /** T303: who also opens a sub-folder that follows its main folder. It ends as soon as somebody chooses for this sub-folder, in the company or on a chantier. */
    static final List<MatrixRow> ALSO = List.of(
            new MatrixRow("02_TECH.PLANS",  "CHEF_CHANTIER", true, false, true, false, false),
            new MatrixRow("02_TECH.FICHES", "CHEF_CHANTIER", true, false, true, false, false),
            new MatrixRow("05_ACHAT.BL",    "MAGASIN",       true, true,  true, false, false));

    /** STANDARD: the values of HYDRA. COMPANY: chosen by the company. PARENT: follows its main folder. */
    public enum Source { STANDARD, COMPANY, PARENT }

    public record Rights(String roleCode, boolean canRead, boolean canUpload, boolean canDownload, boolean canApprove, boolean canDelete) {
        static Rights of(MatrixRow m) { return new Rights(m.roleCode(), m.read(), m.upload(), m.download(), m.approve(), m.delete()); }
        static Rights all(String role) { return new Rights(role, true, true, true, true, true); }
        boolean any() { return canRead || canUpload || canDownload || canApprove || canDelete; }
        Rights readable() { return new Rights(roleCode, true, canUpload, canDownload, canApprove, canDelete); }
    }

    /** byHand: chantiers where somebody changed this folder on the chantier itself. also: who opens it besides those of its main folder (T303). */
    public record Folder(String code, String name, String parentCode, Source source, boolean holdsPrices, int byHand, List<Rights> rights, List<Rights> also) {}

    public record RoleName(String code, String label, boolean seesPrices) {}

    /** What the second edition opens, for a company that still follows the first. */
    public record Offer(String folder, String role, boolean canUpload) {}

    /** offer: empty when the company follows the values of today. mayAccept: only the gérant widens rights for everybody at once. */
    public record Page(List<Folder> folders, List<RoleName> roles, int chantiers, List<Offer> offer, boolean mayAccept) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final EventLogService audit;

    public FolderDefaults(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit) {
        this.jdbc = jdbc;
        this.users = users;
        this.audit = audit;
    }

    public AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow();
    }

    public Page page(AppUser me) {
        UUID orgId = me.getOrgId();
        boolean second = second(orgId);
        Map<String, List<Rights>> own = own(orgId);
        Map<String, Integer> byHand = byHand(orgId);
        List<Folder> folders = jdbc.query("""
                select distinct on (code) code, name, parent_code, sort_order from doc_folder_template
                 where org_id = ? or org_id is null order by code, (org_id is null)
                """, (rs, n) -> {
            String code = rs.getString(1), parent = rs.getString(3);
            List<Rights> mine = own.get(key(code)), rights = mine != null ? mine : standard(code);
            Source source = mine != null ? Source.COMPANY : rights.isEmpty() && parent != null ? Source.PARENT : Source.STANDARD;
            return new Folder(code, rs.getString(2), parent, source, PRICES.equals(code), byHand.getOrDefault(key(code), 0), rights, source == Source.PARENT && second ? also(code) : List.of());
        }, orgId);
        List<RoleName> roles = jdbc.query("""
                select distinct on (r.code) r.code, r.label,
                       exists (select 1 from role_permission rp where rp.role_id = r.id and rp.permission_id = 'CLIENT_PRICE_READ')
                  from role r where r.org_id = ? or r.org_id is null order by r.code, (r.org_id is null)
                """, (rs, n) -> new RoleName(rs.getString(1), rs.getString(2), rs.getBoolean(3)), orgId);
        Integer chantiers = jdbc.queryForObject("select count(*) from project where org_id = ?", Integer.class, orgId);
        return new Page(folders, roles, chantiers == null ? 0 : chantiers, second ? List.of() : offer(folders, roles), Boolean.TRUE.equals(me.getIsOwner()));
    }

    private static List<Offer> offer(List<Folder> folders, List<RoleName> roles) {
        return folders.stream().filter(f -> f.source() == Source.PARENT).flatMap(f -> also(f.code()).stream().map(r -> new Offer(f.name(),
                roles.stream().filter(x -> x.code().equals(r.roleCode())).map(RoleName::label).findFirst().orElse(r.roleCode()), r.canUpload()))).toList();
    }

    /** The company follows the values of today; one that was there before waits for its gérant. */
    private boolean second(UUID orgId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select folder_edition >= 2 from organization where id = ?", Boolean.class, orgId));
    }

    private static List<Rights> also(String code) { return ALSO.stream().filter(m -> m.prefix().equals(code)).map(Rights::of).toList(); }

    /** The gérant has something to answer: said once on the home page, then it stays on the page of the folders. */
    public boolean waits(AppUser me) {
        return Boolean.TRUE.equals(me.getIsOwner()) && Boolean.TRUE.equals(jdbc.queryForObject(
                "select folder_edition < 2 and folder_edition_said_at is null from organization where id = ?", Boolean.class, me.getOrgId()));
    }

    /** yes: the chantiers of today and of tomorrow follow, except where somebody chose for the sub-folder. */
    @Transactional
    public void answer(AppUser gerant, boolean yes) {
        jdbc.update("update organization set folder_edition = case when ? then 2 else folder_edition end, folder_edition_said_at = now() where id = ? and folder_edition < 2", yes, gerant.getOrgId());
        audit.log("FOLDER_DEFAULT_CHANGED", "organization", gerant.getOrgId(), "{\"edition\":2,\"accepted\":" + yes + "}");
    }

    /** The rights a new folder starts with. Empty: it follows its main folder. */
    List<Rights> rightsFor(UUID orgId, String code) {
        return rights(own(orgId), code);
    }

    /** The company chooses. The chantiers of today follow, except where somebody decided on the chantier itself. */
    @Transactional
    public void change(AppUser me, String code, List<Rights> asked) {
        requireFolder(me.getOrgId(), code);
        Map<String, Rights> next = new LinkedHashMap<>();
        next.put(OWNER, Rights.all(OWNER));
        for (Rights r : asked == null ? List.<Rights>of() : asked) {
            if (r.roleCode() == null || OWNER.equals(r.roleCode()) || !r.any()) continue;
            FolderAccessService.refuseFinanceFolder(r.roleCode(), code);
            next.put(r.roleCode(), r.readable());
        }
        Set<String> known = Set.copyOf(jdbc.queryForList("select code from role where org_id = ? or org_id is null", String.class, me.getOrgId()));
        next.keySet().stream().filter(c -> !known.contains(c)).findFirst().ifPresent(c -> {
            throw new BadRequestException("ROLE_NOT_FOUND", "Rôle introuvable : " + c);
        });
        Map<String, Rights> before = byRole(rightsFor(me.getOrgId(), code));
        String key = key(code);
        Map<String, Rights> stored = byRole(own(me.getOrgId()).getOrDefault(key, List.of()));
        for (String gone : stored.keySet()) {
            if (!next.containsKey(gone)) jdbc.update("delete from folder_access_default where org_id = ? and folder_code = ? and role_code = ?", me.getOrgId(), key, gone);
        }
        for (Rights r : next.values()) {
            if (r.equals(stored.get(r.roleCode()))) continue;
            jdbc.update("""
                    insert into folder_access_default (org_id, folder_code, role_code, can_read, can_upload, can_download, can_approve, can_delete, updated_by)
                    values (?, ?, ?, true, ?, ?, ?, ?, ?)
                    on conflict (org_id, folder_code, role_code) do update set can_upload = excluded.can_upload, can_download = excluded.can_download,
                           can_approve = excluded.can_approve, can_delete = excluded.can_delete, updated_by = excluded.updated_by, updated_at = now()
                    """, me.getOrgId(), key, r.roleCode(), r.canUpload(), r.canDownload(), r.canApprove(), r.canDelete(), me.getId());
        }
        follow(me.getOrgId(), code, before, next);
        audit.log("FOLDER_DEFAULT_CHANGED", "organization", me.getOrgId(), "{\"folder\":\"" + code + "\"}");
    }

    /** Back to the values of HYDRA, or to the main folder for a sub-folder. */
    @Transactional
    public void reset(AppUser me, String code) {
        requireFolder(me.getOrgId(), code);
        Map<String, Rights> before = byRole(rightsFor(me.getOrgId(), code)), next = byRole(standard(code));
        jdbc.update("delete from folder_access_default where org_id = ? and folder_code = ?", me.getOrgId(), key(code));
        if (next.isEmpty()) {
            // A sub-folder without rows follows its main folder. One chosen by hand on its chantier keeps its rows.
            jdbc.update("""
                    delete from folder_access a using doc_folder f, project p
                     where f.id = a.folder_id and p.id = f.project_id and p.org_id = ? and f.code = ?
                       and not exists (select 1 from folder_access h where h.folder_id = f.id and h.granted_by is not null)
                    """, me.getOrgId(), code);
        } else {
            follow(me.getOrgId(), code, before, next);
        }
        audit.log("FOLDER_DEFAULT_CHANGED", "organization", me.getOrgId(), "{\"folder\":\"" + code + "\",\"standard\":true}");
    }

    /**
     * The folders of today take what changed. granted_by says that a person decided on the chantier: that row stays. A role that had the
     * folder and has no row any more was removed there by a person: it stays out.
     */
    private void follow(UUID orgId, String code, Map<String, Rights> before, Map<String, Rights> next) {
        List<UUID> folders = jdbc.queryForList("""
                select f.id from doc_folder f join project p on p.id = f.project_id
                 where p.org_id = ? and case when ? then f.parent_id is null and left(f.code, 2) = left(?, 2) else f.code = ? end
                """, UUID.class, orgId, isMain(code), code, code);
        Set<UUID> empty = Set.copyOf(jdbc.queryForList("""
                select f.id from doc_folder f join project p on p.id = f.project_id
                 where p.org_id = ? and not exists (select 1 from folder_access a where a.folder_id = f.id)
                """, UUID.class, orgId));
        Set<String> roles = new TreeSet<>(before.keySet());
        roles.addAll(next.keySet());
        for (UUID folder : folders) {
            if (empty.contains(folder)) {
                write(folder, List.copyOf(next.values()));
                continue;
            }
            if (before.isEmpty()) continue; // it followed its main folder, and somebody chose its rights on the chantier
            for (String role : roles) {
                Rights was = before.get(role), now = next.get(role);
                if (now == null) {
                    jdbc.update("delete from folder_access where folder_id = ? and role_code = ? and granted_by is null", folder, role);
                } else if (was == null) {
                    write(folder, List.of(now));
                } else if (!now.equals(was)) {
                    jdbc.update("""
                            update folder_access set can_read = true, can_upload = ?, can_download = ?, can_approve = ?, can_delete = ?
                             where folder_id = ? and role_code = ? and granted_by is null
                            """, now.canUpload(), now.canDownload(), now.canApprove(), now.canDelete(), folder, role);
                }
            }
        }
    }

    /** Adds the rows; one that exists already is left as it is. */
    int write(UUID folderId, List<Rights> rights) {
        int written = 0;
        for (Rights r : rights) {
            written += jdbc.update("""
                    insert into folder_access (folder_id, role_code, can_read, can_upload, can_download, can_approve, can_delete)
                    values (?, ?, ?, ?, ?, ?, ?)
                    on conflict (folder_id, role_code) where role_code is not null do nothing
                    """, folderId, r.roleCode(), r.canRead(), r.canUpload(), r.canDownload(), r.canApprove(), r.canDelete());
        }
        return written;
    }

    /** On its own, because the caller may only be reading. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void seedApart(UUID projectId) {
        int written = seed(projectId);
        if (written > 0) audit.log("FOLDER_ACCESS_SEEDED", "project", projectId, "{\"grants\":" + written + "}");
    }

    /** Folders of the chantier that should have rows and have none yet: main folders, and the sub-folders with their own rights.
     *  Always in the same order: two first visits at the same moment wait for each other, they never block each other. */
    int seed(UUID projectId) {
        List<UUID> org = jdbc.queryForList("select org_id from project where id = ?", UUID.class, projectId);
        if (org.isEmpty()) return 0;
        List<Map<String, Object>> folders = jdbc.queryForList("""
                select f.id, f.code from doc_folder f
                 where f.project_id = ? and not exists (select 1 from folder_access a where a.folder_id = f.id)
                   and (f.parent_id is null or f.code = ? or f.code in (select folder_code from folder_access_default where org_id = ?))
                 order by f.id
                """, projectId, PRICES, org.getFirst());
        if (folders.isEmpty()) return 0;
        Map<String, List<Rights>> own = own(org.getFirst());
        int written = 0;
        for (Map<String, Object> f : folders) written += write((UUID) f.get("id"), rights(own, (String) f.get("code")));
        return written;
    }

    // ── helpers ──────────────────────────────────────────────────────────

    private static List<Rights> rights(Map<String, List<Rights>> own, String code) {
        List<Rights> mine = own.get(key(code));
        return mine != null ? mine : standard(code);
    }

    private static List<Rights> standard(String code) {
        return FolderAccessService.MATRIX.stream().filter(m -> m.prefix().equals(key(code))).map(Rights::of).toList();
    }

    /** A main folder is known by its two digits (old chantiers have '01 ADMIN' or '07_INT'), a sub-folder by its whole code. */
    private static String key(String code) {
        return code == null ? "" : isMain(code) && code.length() > 2 ? code.substring(0, 2) : code;
    }

    private static boolean isMain(String code) {
        return !code.contains(".");
    }

    private static Map<String, Rights> byRole(List<Rights> rights) {
        return rights.stream().collect(Collectors.toMap(Rights::roleCode, r -> r, (a, b) -> a, LinkedHashMap::new));
    }

    private Map<String, List<Rights>> own(UUID orgId) {
        Map<String, List<Rights>> out = new LinkedHashMap<>();
        jdbc.query("""
                select folder_code, role_code, can_read, can_upload, can_download, can_approve, can_delete
                  from folder_access_default where org_id = ? order by folder_code, role_code
                """, rs -> {
            out.computeIfAbsent(rs.getString(1), k -> new java.util.ArrayList<>())
                    .add(new Rights(rs.getString(2), rs.getBoolean(3), rs.getBoolean(4), rs.getBoolean(5), rs.getBoolean(6), rs.getBoolean(7)));
        }, orgId);
        return out;
    }

    private Map<String, Integer> byHand(UUID orgId) {
        Map<String, Integer> out = new LinkedHashMap<>();
        jdbc.query("""
                select case when f.parent_id is null then left(f.code, 2) else f.code end, count(distinct f.id)
                  from folder_access a join doc_folder f on f.id = a.folder_id join project p on p.id = f.project_id
                 where p.org_id = ? and a.granted_by is not null and f.code is not null group by 1
                """, rs -> { out.put(rs.getString(1), rs.getInt(2)); }, orgId);
        return out;
    }

    private void requireFolder(UUID orgId, String code) {
        Integer n = jdbc.queryForObject("select count(*) from doc_folder_template where code = ? and (org_id = ? or org_id is null)", Integer.class, code, orgId);
        if (n == null || n == 0) throw new ResourceNotFoundException("FOLDER_NOT_FOUND", "Dossier introuvable");
    }
}
