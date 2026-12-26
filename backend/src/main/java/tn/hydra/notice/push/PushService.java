package tn.hydra.notice.push;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.notice.push.PushRules.Hours;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.security.GeneralSecurityException;
import java.time.Instant;
import java.time.LocalTime;
import java.util.Base64;
import java.util.List;
import java.util.UUID;

/** T184: my yes on this device, my devices, and the choice of the company. The address and the keys of a browser never come back in an answer. */
@Service
public class PushService {

    static final Hours USUAL = new Hours(LocalTime.of(7, 0), LocalTime.of(19, 0), false);
    private static final int MOST = 10;

    public record Device(UUID id, String name, Instant since, Instant toldAt) {}

    /** ready false: this server has no key, nothing leaves. key: for the browser. */
    public record Mine(boolean ready, String key, boolean companyOn, LocalTime from, LocalTime to, boolean sunday, List<Device> devices) {}

    /** What the browser gives after « Autoriser ». */
    public record Browser(String endpoint, String p256dh, String auth) {}

    /** device: null when this browser is told nothing for me. stopped: I removed it from another device, it must not say yes again by itself. */
    public record Here(UUID device, boolean stopped) {}

    /** people: how many said yes, never who. */
    public record Settings(boolean ready, boolean on, LocalTime from, LocalTime to, boolean sunday, long people) {}

    public record Change(Boolean on, LocalTime from, LocalTime to, Boolean sunday) {}

    /** The hours of the company, « 07:00 », for the app of the site: it tells its person itself (PT10). */
    public record SiteHours(String from, String to, boolean sunday) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final PushKeys keys;
    private final PushSender sender;
    private final EventLogService audit;

    public PushService(JdbcTemplate jdbc, AppUserRepository users, PushKeys keys, PushSender sender, EventLogService audit) {
        this.jdbc = jdbc;
        this.users = users;
        this.keys = keys;
        this.sender = sender;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Mine mine(Authentication auth) {
        AppUser me = me(auth);
        Settings s = company(me);
        return new Mine(keys.ready(), keys.shared(), s.on(), s.from(), s.to(), s.sunday(), jdbc.query(
                "select id, name, created_at, told_at from push_device where org_id = ? and user_id = ? and removed_at is null order by created_at desc",
                (rs, i) -> new Device(rs.getObject(1, UUID.class), rs.getString(2), rs.getTimestamp(3).toInstant(), rs.getTimestamp(4) == null ? null : rs.getTimestamp(4).toInstant()),
                me.getOrgId(), me.getId()));
    }

    /** PT1. Pressed twice, or by the next visit of the same browser: one line. Another person had this browser: it is his no more. */
    @Transactional
    public UUID yes(Authentication auth, Browser b, String agent) {
        if (!keys.ready()) throw new BusinessRuleException("PUSH_OFF", "Les notifications ne sont pas réglées sur ce serveur : demandez à la personne qui l'installe.");
        if (b == null || b.endpoint() == null || b.endpoint().length() > 2000 || !sender.known(b.endpoint())) {
            throw new BadRequestException("PUSH_SERVICE", "Ce navigateur utilise un service de notification que HYDRA ne connaît pas. Essayez avec Chrome, Edge, Firefox ou Safari.");
        }
        if (!keysAreRight(b)) throw new BadRequestException("PUSH_KEYS", "Le navigateur n'a pas donné une réponse complète. Rechargez la page et recommencez.");
        AppUser me = me(auth);
        jdbc.queryForObject("select hydra_push_free(?, ?)", Object.class, b.endpoint(), me.getId());
        UUID id = jdbc.queryForObject("""
                insert into push_device (org_id, user_id, endpoint, p256dh, auth, name) values (?, ?, ?, ?, ?, ?)
                on conflict (endpoint) do update set p256dh = excluded.p256dh, auth = excluded.auth, name = excluded.name, removed_at = null returning id
                """, UUID.class, me.getOrgId(), me.getId(), b.endpoint(), b.p256dh(), b.auth(), DeviceName.of(agent));
        jdbc.update("delete from push_device where org_id = ? and user_id = ? and id not in (select id from push_device where org_id = ? and user_id = ? order by created_at desc limit ?)",
                me.getOrgId(), me.getId(), me.getOrgId(), me.getId(), MOST);
        return id;
    }

    /** At each opening of HYDRA in a browser that said yes: is it still for me? */
    @Transactional
    public Here here(Authentication auth, String endpoint) {
        AppUser me = me(auth);
        Object[] mine = {me.getOrgId(), me.getId(), endpoint == null ? "" : endpoint};
        boolean stopped = jdbc.update("delete from push_device where org_id = ? and user_id = ? and endpoint = ? and removed_at is not null", mine) > 0;
        return new Here(jdbc.query("select id from push_device where org_id = ? and user_id = ? and endpoint = ?", rs -> rs.next() ? rs.getObject(1, UUID.class) : null, mine), stopped);
    }

    @Transactional
    public void remove(Authentication auth, UUID device) {
        AppUser me = me(auth);
        if (jdbc.update("update push_device set removed_at = now() where id = ? and org_id = ? and user_id = ? and removed_at is null", device, me.getOrgId(), me.getId()) == 0) {
            throw new ResourceNotFoundException("DEVICE_NOT_FOUND", "Cet appareil n'est plus dans votre liste.");
        }
    }

    /** PT9: this browser signs out. Silent: it may never have said yes. */
    @Transactional
    public void signedOut(Authentication auth, UUID device) {
        if (device != null) users.findByEmail(auth.getName()).ifPresent(me -> jdbc.update("delete from push_device where id = ? and user_id = ?", device, me.getId()));
    }

    /** « Essayer »: to my own devices, at any hour. */
    public void tryIt(Authentication auth) {
        AppUser me = me(auth);
        record Address(UUID id, String endpoint, String p256dh, String auth) {}
        List<Address> all = jdbc.query("select id, endpoint, p256dh, auth from push_device where org_id = ? and user_id = ? and removed_at is null",
                (rs, i) -> new Address(rs.getObject(1, UUID.class), rs.getString(2), rs.getString(3), rs.getString(4)), me.getOrgId(), me.getId());
        boolean sent = false;
        for (Address a : all) {
            PushSender.Result r = sender.send(a.endpoint(), a.p256dh(), a.auth(), PushJob.body(new PushRules.Words("Essai réussi : vous serez prévenu ici.", "/mon-compte")), false);
            if (r == PushSender.Result.GONE) jdbc.update("delete from push_device where id = ?", a.id());
            sent |= r == PushSender.Result.SENT;
        }
        if (!sent) throw new BusinessRuleException("PUSH_FAILED", "L'essai n'est pas parti. Retirez cet appareil, puis dites oui de nouveau.");
    }

    @Transactional(readOnly = true)
    public Settings settings(Authentication auth) { return company(me(auth)); }

    @Transactional
    public Settings change(Authentication auth, Change c) {
        if (c == null || c.on() == null || c.from() == null || c.to() == null || c.sunday() == null) {
            throw new BadRequestException("NOTICE_REQUIRED", "Indiquez si les notifications sont permises, et à quelles heures.");
        }
        if (!c.from().isBefore(c.to())) throw new BadRequestException("NOTICE_HOUR", "L'heure de fin doit être après l'heure de début.");
        AppUser me = me(auth);
        Settings before = company(me);
        jdbc.update("""
                insert into notice_setting (org_id, push_on, push_from, push_to, push_sunday, updated_by) values (?, ?, ?, ?, ?, ?)
                on conflict (org_id) do update set push_on = excluded.push_on, push_from = excluded.push_from, push_to = excluded.push_to, push_sunday = excluded.push_sunday,
                                                   updated_by = excluded.updated_by, updated_at = now()
                """, me.getOrgId(), c.on(), c.from(), c.to(), c.sunday(), me.getId());
        audit.log("NOTICE_SETTINGS_CHANGED", "notice_setting", me.getOrgId(), "{\"pushOn\":[" + before.on() + "," + c.on() + "],\"pushHours\":[\"" + before.from() + "-" + before.to()
                + "\",\"" + c.from() + "-" + c.to() + "\"],\"pushSunday\":[" + before.sunday() + "," + c.sunday() + "]}");
        return company(me);
    }

    /** Null: the company wants no notification. */
    @Transactional(readOnly = true)
    public SiteHours siteHours(AppUser me) {
        Settings s = company(me);
        return s.on() ? new SiteHours(s.from().toString(), s.to().toString(), s.sunday()) : null;
    }

    private Settings company(AppUser me) {
        long people = jdbc.queryForObject("select count(distinct d.user_id) from push_device d join app_user u on u.id = d.user_id and u.is_active where d.org_id = ? and d.removed_at is null", Long.class, me.getOrgId());
        return jdbc.query("select push_on, push_from, push_to, push_sunday from notice_setting where org_id = ?", rs -> rs.next()
                ? new Settings(keys.ready(), rs.getBoolean(1), rs.getObject(2, LocalTime.class), rs.getObject(3, LocalTime.class), rs.getBoolean(4), people)
                : new Settings(keys.ready(), true, USUAL.from(), USUAL.to(), USUAL.sunday(), people), me.getOrgId());
    }

    private static boolean keysAreRight(Browser b) {
        try {
            PushKeys.open(Base64.getUrlDecoder().decode(b.p256dh()));
            return Base64.getUrlDecoder().decode(b.auth()).length == 16;
        } catch (GeneralSecurityException | IllegalArgumentException | NullPointerException e) {
            return false;
        }
    }

    private AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(); }
}
