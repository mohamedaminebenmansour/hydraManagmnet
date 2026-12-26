package tn.hydra.auth.support;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.JsonText;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.security.OwnerDoor;
import tn.hydra.user.AppUser;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** T201 (docs/modules/platform/partir-et-support.md PS1 to PS7): the gérant lets the support in for some hours, sees what was read, and closes. */
@Service
public class SupportAccess {

    static final Set<Integer> HOURS = Set.of(2, 4, 8, 24);
    /** Without the signs that look alike: 0 O, 1 I L, U V. 30 signs, 12 times: nobody finds it by trying. */
    private static final String SIGNS = "23456789ABCDEFGHJKMNPQRSTVWXYZ";
    private static final SecureRandom RANDOM = new SecureRandom();

    public record Ask(UUID id, String reason, Integer hours, UUID roleId, UUID projectId) { }

    public record Opened(UUID id, String code, OffsetDateTime until) { }

    public record Read(String place, int times, OffsetDateTime lastAt) { }

    public record Access(UUID id, String reason, String role, String project, String openedBy, OffsetDateTime openedAt, OffsetDateTime endsAt, OffsetDateTime closedAt, String closedBy, OffsetDateTime enteredAt,
                         String enteredBy, List<Read> read) { }

    public record Role(UUID id, String label, boolean oneSite) { }

    public record Page(Access open, List<Access> past, List<Role> roles) { }

    private final JdbcTemplate jdbc;
    private final OwnerDoor door;
    private final EventLogService audit;

    SupportAccess(JdbcTemplate jdbc, OwnerDoor door, EventLogService audit) {
        this.jdbc = jdbc;
        this.door = door;
        this.audit = audit;
    }

    @Transactional
    public Page page(Authentication auth) {
        UUID org = door.owner(auth).getOrgId();
        closeEnded(org);
        List<Access> all = jdbc.query("""
                select a.id, a.reason, r.label, p.name, coalesce(o.full_name, o.email), a.opened_at, a.ends_at, a.closed_at, coalesce(c.full_name, c.email), a.entered_at, a.entered_by
                  from support_access a join role r on r.id = a.role_id left join project p on p.id = a.project_id join app_user o on o.id = a.opened_by left join app_user c on c.id = a.closed_by
                 where a.org_id = ? order by a.opened_at desc limit 20
                """, (r, i) -> new Access(r.getObject(1, UUID.class), r.getString(2), r.getString(3), r.getString(4), r.getString(5), r.getObject(6, OffsetDateTime.class), r.getObject(7, OffsetDateTime.class),
                r.getObject(8, OffsetDateTime.class), r.getString(9), r.getObject(10, OffsetDateTime.class), r.getString(11), read(org, r.getObject(1, UUID.class))), org);
        return new Page(all.stream().filter(a -> a.closedAt() == null).findFirst().orElse(null), all.stream().filter(a -> a.closedAt() != null).toList(), jdbc.query(
                "select id, label, scope_type <> 'ALL' from role where (org_id = ? or org_id is null) and code <> 'SOUS_TRAITANT' order by label", (r, i) -> new Role(r.getObject(1, UUID.class), r.getString(2), r.getBoolean(3)), org));
    }

    private List<Read> read(UUID org, UUID access) {
        return jdbc.query("select place, times, last_at from support_view where org_id = ? and access_id = ? order by last_at desc", (r, i) -> new Read(r.getString(1), r.getInt(2), r.getObject(3, OffsetDateTime.class)), org, access);
    }

    /** The code is in this answer and nowhere else: HYDRA keeps only its print. */
    @Transactional
    public Opened open(Authentication auth, Ask ask) {
        AppUser me = door.owner(auth);
        UUID org = me.getOrgId();
        if (ask.id() == null || ask.hours() == null || !HOURS.contains(ask.hours())) throw new BadRequestException("SUPPORT_HOURS", "Choisissez 2, 4, 8 ou 24 heures.");
        String reason = ask.reason() == null ? "" : ask.reason().strip();
        if (reason.length() < 3 || reason.length() > 300) throw new BadRequestException("SUPPORT_REASON", "Dites en quelques mots pourquoi vous ouvrez l'accès.");
        Role role = jdbc.query("select id, label, scope_type <> 'ALL' from role where id = ? and (org_id = ? or org_id is null)", (r, i) -> new Role(r.getObject(1, UUID.class), r.getString(2), r.getBoolean(3)), ask.roleId(), org)
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("ROLE_NOT_FOUND", "Rôle introuvable."));
        UUID project = role.oneSite() ? ask.projectId() : null;
        if (role.oneSite() && project == null) throw new BadRequestException("SUPPORT_SITE", "Ce rôle voit un chantier : choisissez lequel.");
        if (project != null && !Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from project where id = ? and org_id = ?)", Boolean.class, project, org)))
            throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
        closeEnded(org);
        String code = code();
        OffsetDateTime until;
        try {
            until = jdbc.queryForObject("""
                    insert into support_access (id, org_id, reason, role_id, project_id, code_hash, opened_by, opened_at, ends_at)
                    values (?, ?, ?, ?, ?, ?, ?, now(), now() + make_interval(hours => ?)) returning ends_at
                    """, OffsetDateTime.class, ask.id(), org, reason, role.id(), project, print(code), me.getId(), ask.hours());
        } catch (DuplicateKeyException one) {
            throw new BusinessRuleException("SUPPORT_ALREADY_OPEN", "Un accès est déjà ouvert. Fermez-le d'abord pour en ouvrir un autre.");
        }
        UUID support = supportOf(org);
        forget(support);
        jdbc.update("insert into user_role (user_id, role_id, assigned_by) values (?, ?, ?)", support, role.id(), me.getId());
        if (project != null) jdbc.update("insert into project_member (project_id, user_id, project_role, can_upload, created_by) values (?, ?, 'VIEWER', false, ?)", project, support, me.getId());
        audit.log("SUPPORT_OPENED", "support_access", ask.id(), "{\"hours\":" + ask.hours() + ",\"role\":\"" + JsonText.escape(role.label()) + "\",\"reason\":\"" + JsonText.escape(reason) + "\"}");
        return new Opened(ask.id(), code.replaceAll("(.{4})(?=.)", "$1-"), until);
    }

    /** Closed twice is closed. */
    @Transactional
    public void close(Authentication auth, UUID id) {
        AppUser me = door.owner(auth);
        UUID org = me.getOrgId();
        closeEnded(org);
        if (jdbc.update("update support_access set closed_at = now(), closed_by = ? where id = ? and org_id = ? and closed_at is null", me.getId(), id, org) == 1) {
            forget(supportOf(org));
            audit.log("SUPPORT_CLOSED", "support_access", id, null);
        } else if (!Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from support_access where id = ? and org_id = ?)", Boolean.class, id, org)))
            throw new ResourceNotFoundException("SUPPORT_NOT_FOUND", "Cet accès n'existe pas.");
    }

    /** PS6: the hour came. The door was already shut; this writes it in the history, dated at the hour. */
    @Transactional
    public void closeEnded(UUID org) {
        for (UUID id : jdbc.queryForList("update support_access set closed_at = ends_at where org_id = ? and closed_at is null and ends_at <= now() returning id", UUID.class, org)) {
            forget(supportOf(org));
            audit.logAs(org, null, "SUPPORT_CLOSED_ALONE", "support_access", id, null);
        }
    }

    /** PS7: one person by company, never active: it only carries the rights of the open access. */
    private UUID supportOf(UUID org) {
        jdbc.update("""
                insert into app_user (id, org_id, email, password_hash, full_name, is_owner, is_active, must_change_password, is_support)
                values (gen_random_uuid(), ?, ?, '-', 'Support HYDRA', false, false, false, true) on conflict do nothing
                """, org, "support@" + org + ".invalid");
        return jdbc.queryForObject("select id from app_user where org_id = ? and is_support", UUID.class, org);
    }

    private void forget(UUID support) {
        jdbc.update("delete from user_role where user_id = ?", support);
        jdbc.update("delete from project_member where user_id = ?", support);
    }

    private static String code() {
        StringBuilder c = new StringBuilder();
        for (int i = 0; i < 12; i++) c.append(SIGNS.charAt(RANDOM.nextInt(SIGNS.length())));
        return c.toString();
    }

    /** « k7qm 2fxd 9tra » and « K7QM-2FXD-9TRA » are the same code. */
    static String print(String code) {
        try {
            String plain = code.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(plain.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
