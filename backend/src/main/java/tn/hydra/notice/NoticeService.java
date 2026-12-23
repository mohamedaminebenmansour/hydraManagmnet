package tn.hydra.notice;

import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.mail.MailService;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/** T81: the choice of the company, the choice of each person, and the example. */
@Service
public class NoticeService {

    /** The last morning: how many e-mails left, how many did not. */
    public record Last(LocalDate day, long sent, long failed) {}

    /** mailReady false: no e-mail service on this server; nothing leaves, even turned on. */
    public record Settings(boolean mailReady, boolean dailyOn, LocalTime dailyAt, Last last, boolean mondayOn, List<Reader> readers, Last lastMonday) {}

    /** Someone who may open the company dashboard; chosen: receives the Monday report (MR2). */
    public record Reader(UUID id, String name, boolean chosen) {}

    /** mondayOn, readers: null = unchanged. */
    public record Change(Boolean dailyOn, LocalTime dailyAt, Boolean mondayOn, Set<UUID> readers) {}

    /** companyOn: the company turned it on. daily: this person wants it. */
    public record Mine(boolean mailReady, boolean companyOn, LocalTime dailyAt, boolean daily) {}

    public record MyChoice(Boolean daily) {}

    public record Example(String subject, List<NoticeWords.Line> lines) {}

    private record Row(boolean on, LocalTime at, boolean monday) {}

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final MailService mail;
    private final NoticeLetter letters;
    private final EventLogService audit;

    public NoticeService(JdbcTemplate jdbc, AppUserRepository users, MailService mail, NoticeLetter letters, EventLogService audit) {
        this.jdbc = jdbc;
        this.users = users;
        this.mail = mail;
        this.letters = letters;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public Settings settings(Authentication auth) {
        AppUser me = me(auth);
        Row r = row(me);
        return new Settings(mail.isEnabled(), r.on(), r.at(), last(me, NoticeKind.DAILY), r.monday(), readers(me), last(me, NoticeKind.MONDAY));
    }

    private Last last(AppUser me, NoticeKind kind) {
        return jdbc.query("""
                select day, count(*) filter (where state = 'SENT'), count(*) filter (where state in ('SENDING', 'FAILED')) from notice_sent
                 where org_id = ? and kind = ? and state <> 'NOTHING' group by day order by day desc limit 1
                """, rs -> rs.next() ? new Last(rs.getObject(1, LocalDate.class), rs.getLong(2), rs.getLong(3)) : null, me.getOrgId(), kind.name());
    }

    private List<Reader> readers(AppUser me) {
        return jdbc.query("""
                select u.id, coalesce(nullif(trim(u.full_name), ''), u.email), exists (select 1 from notice_reader n where n.org_id = u.org_id and n.user_id = u.id)
                  from app_user u where u.org_id = ? and u.is_active and hydra_has_permission(u.id, 'BANK_READ') and hydra_has_permission(u.id, 'CASH_READ')
                 order by 2, 1
                """, (rs, i) -> new Reader(rs.getObject(1, UUID.class), rs.getString(2), rs.getBoolean(3)), me.getOrgId());
    }

    @Transactional
    public Settings change(Authentication auth, Change c) {
        if (c == null || c.dailyOn() == null || c.dailyAt() == null) {
            throw new BadRequestException("NOTICE_REQUIRED", "Indiquez si l'e-mail du matin est envoyé, et à quelle heure.");
        }
        if (c.dailyAt().isBefore(NoticeRules.FIRST) || c.dailyAt().isAfter(NoticeRules.LAST)) {
            throw new BadRequestException("NOTICE_HOUR", "Choisissez une heure entre 05:00 et 12:00 : c'est l'e-mail du matin.");
        }
        AppUser me = me(auth);
        Row before = row(me);
        if (c.readers() != null) name(me, c.readers());
        boolean monday = c.mondayOn() == null ? before.monday() : c.mondayOn();
        if (monday && readers(me).stream().noneMatch(Reader::chosen)) {
            throw new BadRequestException("NOTICE_NO_READER", "Choisissez au moins une personne qui reçoit le récap du lundi.");
        }
        jdbc.update("""
                insert into notice_setting (org_id, daily_on, daily_at, monday_on, updated_by) values (?, ?, ?, ?, ?)
                on conflict (org_id) do update set daily_on = excluded.daily_on, daily_at = excluded.daily_at, monday_on = excluded.monday_on,
                                                   updated_by = excluded.updated_by, updated_at = now()
                """, me.getOrgId(), c.dailyOn(), c.dailyAt(), monday, me.getId());
        audit.log("NOTICE_SETTINGS_CHANGED", "notice_setting", me.getOrgId(), "{\"dailyOn\":[" + before.on() + "," + c.dailyOn()
                + "],\"dailyAt\":[\"" + before.at() + "\",\"" + c.dailyAt() + "\"],\"mondayOn\":[" + before.monday() + "," + monday + "]}");
        return settings(auth);
    }

    /** MR2: the persons named, all at once. Someone who may not read the company money is refused, not ignored. */
    private void name(AppUser me, Set<UUID> chosen) {
        Set<UUID> allowed = readers(me).stream().map(Reader::id).collect(Collectors.toSet());
        if (!allowed.containsAll(chosen)) {
            throw new BadRequestException("NOTICE_READER", "Une des personnes choisies ne peut pas voir l'argent de la société : le récap ne peut pas lui être envoyé.");
        }
        UUID[] ids = chosen.toArray(UUID[]::new);
        jdbc.update("delete from notice_reader where org_id = ? and not (user_id = any(?))", me.getOrgId(), ids);
        jdbc.update("insert into notice_reader (org_id, user_id, created_by) select ?, x, ? from unnest(?::uuid[]) x on conflict do nothing",
                me.getOrgId(), me.getId(), ids);
    }

    @Transactional(readOnly = true)
    public Mine mine(Authentication auth) {
        AppUser me = me(auth);
        Row r = row(me);
        boolean refused = Boolean.TRUE.equals(jdbc.queryForObject(
                "select exists (select 1 from notice_refusal where org_id = ? and user_id = ? and kind = 'DAILY')", Boolean.class, me.getOrgId(), me.getId()));
        return new Mine(mail.isEnabled(), r.on(), r.at(), !refused);
    }

    @Transactional
    public Mine choose(Authentication auth, MyChoice c) {
        if (c == null || c.daily() == null) throw new BadRequestException("NOTICE_REQUIRED", "Dites oui ou non.");
        AppUser me = me(auth);
        if (c.daily()) {
            jdbc.update("delete from notice_refusal where org_id = ? and user_id = ? and kind = 'DAILY'", me.getOrgId(), me.getId());
        } else {
            jdbc.update("insert into notice_refusal (org_id, user_id, kind) values (?, ?, 'DAILY') on conflict do nothing", me.getOrgId(), me.getId());
        }
        return mine(auth);
    }

    /** What I would receive now. */
    public Example example(Authentication auth) {
        NoticeLetter.Letter l = letters.write(auth);
        return new Example(l.lines().isEmpty() ? null : l.subject(), l.lines());
    }

    /** MM9: to me only, to check the e-mail service before turning it on for everybody. */
    public void sendExample(Authentication auth, boolean monday) {
        if (!mail.isEnabled()) {
            throw new BadRequestException("MAIL_OFF", "Aucun service d'e-mail n'est réglé sur ce serveur : demandez à la personne qui l'installe.");
        }
        AppUser me = me(auth);
        if (monday && readers(me).stream().noneMatch(r -> r.id().equals(me.getId()))) {    // changing the settings is not seeing the money
            throw new BadRequestException("NOTICE_READER", "Le récap montre l'argent de la société : votre compte ne peut pas le voir.");
        }
        NoticeLetter.Ready l = letters.ready(monday ? NoticeKind.MONDAY : NoticeKind.DAILY, auth, NoticeRules.today(Instant.now()));
        if (l == null) throw new BadRequestException("NOTHING_WAITS", "Rien ne vous attend : il n'y a pas d'e-mail à montrer.");
        if (!mail.deliver(me.getEmail(), l.subject(), l.html(), l.file())) {
            throw new BadRequestException("MAIL_FAILED", "L'e-mail n'est pas parti : le service d'e-mail l'a refusé. Vérifiez ses réglages sur le serveur.");
        }
    }

    private Row row(AppUser me) {
        try {
            return jdbc.queryForObject("select daily_on, daily_at, monday_on from notice_setting where org_id = ?",
                    (rs, i) -> new Row(rs.getBoolean(1), rs.getObject(2, LocalTime.class), rs.getBoolean(3)), me.getOrgId());
        } catch (EmptyResultDataAccessException e) {
            return new Row(false, LocalTime.of(7, 0), false);
        }
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }
}
