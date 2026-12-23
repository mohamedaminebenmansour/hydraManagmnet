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
import java.util.List;

/** T81: the choice of the company, the choice of each person, and the example. */
@Service
public class NoticeService {

    /** The last morning: how many e-mails left, how many did not. */
    public record Last(LocalDate day, long sent, long failed) {}

    /** mailReady false: no e-mail service on this server; nothing leaves, even turned on. */
    public record Settings(boolean mailReady, boolean dailyOn, LocalTime dailyAt, Last last) {}

    public record Change(Boolean dailyOn, LocalTime dailyAt) {}

    /** companyOn: the company turned it on. daily: this person wants it. */
    public record Mine(boolean mailReady, boolean companyOn, LocalTime dailyAt, boolean daily) {}

    public record MyChoice(Boolean daily) {}

    public record Example(String subject, List<NoticeWords.Line> lines) {}

    private record Row(boolean on, LocalTime at) {}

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
        Last last = jdbc.query("""
                select day, count(*) filter (where state = 'SENT'), count(*) filter (where state in ('SENDING', 'FAILED')) from notice_sent
                 where org_id = ? and kind = 'DAILY' and state <> 'NOTHING' group by day order by day desc limit 1
                """, rs -> rs.next() ? new Last(rs.getObject(1, LocalDate.class), rs.getLong(2), rs.getLong(3)) : null, me.getOrgId());
        return new Settings(mail.isEnabled(), r.on(), r.at(), last);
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
        jdbc.update("""
                insert into notice_setting (org_id, daily_on, daily_at, updated_by) values (?, ?, ?, ?)
                on conflict (org_id) do update set daily_on = excluded.daily_on, daily_at = excluded.daily_at,
                                                   updated_by = excluded.updated_by, updated_at = now()
                """, me.getOrgId(), c.dailyOn(), c.dailyAt(), me.getId());
        audit.log("NOTICE_SETTINGS_CHANGED", "notice_setting", me.getOrgId(), "{\"dailyOn\":[" + before.on() + "," + c.dailyOn()
                + "],\"dailyAt\":[\"" + before.at() + "\",\"" + c.dailyAt() + "\"]}");
        return settings(auth);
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
    public void sendExample(Authentication auth) {
        if (!mail.isEnabled()) {
            throw new BadRequestException("MAIL_OFF", "Aucun service d'e-mail n'est réglé sur ce serveur : demandez à la personne qui l'installe.");
        }
        NoticeLetter.Letter l = letters.write(auth);
        if (l.lines().isEmpty()) throw new BadRequestException("NOTHING_WAITS", "Rien ne vous attend : il n'y a pas d'e-mail à montrer.");
        if (!mail.deliver(me(auth).getEmail(), l.subject(), letters.html(l))) {
            throw new BadRequestException("MAIL_FAILED", "L'e-mail n'est pas parti : le service d'e-mail l'a refusé. Vérifiez ses réglages sur le serveur.");
        }
    }

    private Row row(AppUser me) {
        try {
            return jdbc.queryForObject("select daily_on, daily_at from notice_setting where org_id = ?",
                    (rs, i) -> new Row(rs.getBoolean(1), rs.getObject(2, LocalTime.class)), me.getOrgId());
        } catch (EmptyResultDataAccessException e) {
            return new Row(false, LocalTime.of(7, 0));
        }
    }

    private AppUser me(Authentication auth) {
        return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user: " + auth.getName()));
    }
}
