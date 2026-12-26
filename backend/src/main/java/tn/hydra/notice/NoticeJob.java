package tn.hydra.notice;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.stereotype.Service;
import tn.hydra.mail.MailService;
import tn.hydra.tenant.TenantContext;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * T81 (D208): sends the morning e-mail and, on Monday, the report (T61, D209). Called every five minutes by {@link NoticeClock}; the database, not the clock, says who already
 * has it, so a second server or a restart changes nothing (BE-14).
 * <p>Each person is read as that person: own company, own rights. No transaction stays open while an e-mail leaves.
 */
@Service
public class NoticeJob {

    private static final Logger log = LoggerFactory.getLogger(NoticeJob.class);

    private record Company(UUID org, LocalTime at, boolean daily, boolean monday) {
        boolean wants(NoticeKind kind) { return kind == NoticeKind.DAILY ? daily : monday; }
    }

    private record Person(UUID id, String email) {}

    /** Owner connection: only to list the companies that turned it on (docs/core/DB-ROLES.md). */
    private final JdbcTemplate system;
    private final JdbcTemplate jdbc;
    private final MailService mail;
    private final NoticeLetter letters;
    private final UserDetailsService accounts;

    public NoticeJob(@Qualifier("system") JdbcTemplate system, JdbcTemplate jdbc, MailService mail, NoticeLetter letters, UserDetailsService accounts) {
        this.system = system;
        this.jdbc = jdbc;
        this.mail = mail;
        this.letters = letters;
        this.accounts = accounts;
    }

    /** One turn of the clock. A company or a person that fails never stops the others. */
    public void turn(Instant now) {
        if (!mail.isEnabled()) return;
        List<Company> on = system.query("select org_id, daily_at, daily_on, monday_on from notice_setting where (daily_on or monday_on) and hydra_company_writes(org_id)",
                (rs, i) -> new Company(rs.getObject(1, UUID.class), rs.getObject(2, LocalTime.class), rs.getBoolean(3), rs.getBoolean(4)));
        for (Company c : on) {
            for (NoticeKind kind : NoticeKind.values()) {
                if (c.wants(kind) && NoticeRules.due(kind, c.at(), now)) company(c.org(), kind, NoticeRules.today(now));
            }
        }
    }

    private void company(UUID org, NoticeKind kind, LocalDate day) {
        for (Person p : TenantContext.callAs(org, null, () -> left(org, kind, day))) {
            try {
                as(org, p, () -> { one(org, p, kind, day); return null; });
            } catch (RuntimeException e) {
                log.warn("[NOTICE] {} e-mail not prepared, user={}", kind, p.id(), e);
            }
        }
    }

    /** MM6, MM7, MR2: who may still receive it today. An account never opened (temporary password) receives nothing. */
    private List<Person> left(UUID org, NoticeKind kind, LocalDate day) {
        return jdbc.query("""
                select u.id, u.email from app_user u
                 where u.org_id = ? and u.is_active and not coalesce(u.must_change_password, false)
                   and (u.absent_until is null or u.absent_until < ?)
                   and not exists (select 1 from notice_refusal r where r.org_id = u.org_id and r.user_id = u.id and r.kind = ?)
                   and not exists (select 1 from notice_sent s where s.org_id = u.org_id and s.user_id = u.id and s.kind = ? and s.day = ?
                                                                 and not (s.state = 'FAILED' and s.tries < ?))
                   and (? = 'DAILY' or (exists (select 1 from notice_reader n where n.org_id = u.org_id and n.user_id = u.id)
                                        and hydra_has_permission(u.id, 'BANK_READ') and hydra_has_permission(u.id, 'CASH_READ')))
                 order by u.id
                """, (rs, i) -> new Person(rs.getObject(1, UUID.class), rs.getString(2)), org, day, kind.name(), kind.name(), day, NoticeRules.TRIES, kind.name());
    }

    private void one(UUID org, Person p, NoticeKind kind, LocalDate day) {
        if (!claim(org, p.id(), kind.name(), day)) return;
        String state = "FAILED";
        try {
            NoticeLetter.Ready letter = letters.ready(kind, SecurityContextHolder.getContext().getAuthentication(), day);
            state = letter == null ? "NOTHING" : mail.deliver(p.email(), letter.subject(), letter.html(), letter.file()) ? "SENT" : "FAILED";
        } finally {
            jdbc.update("update notice_sent set state = ?, last_try = now() where org_id = ? and user_id = ? and kind = ? and day = ?",
                    state, org, p.id(), kind.name(), day);
        }
    }

    /** MM2: true for one caller only. Written before the e-mail: after a crash in between, nobody receives it twice. */
    private boolean claim(UUID org, UUID user, String kind, LocalDate day) {
        try {
            jdbc.queryForObject("""
                    insert into notice_sent as s (org_id, user_id, kind, day, state) values (?, ?, ?, ?, 'SENDING')
                    on conflict (org_id, kind, day, user_id) where item is null do update set state = 'SENDING', tries = s.tries + 1, last_try = now()
                          where s.state = 'FAILED' and s.tries < ?
                    returning id
                    """, UUID.class, org, user, kind, day, NoticeRules.TRIES);
            return true;
        } catch (EmptyResultDataAccessException e) {
            return false;
        }
    }

    /** Runs the block with the company, the identity and the rights of this person, then forgets them. */
    private <T> T as(UUID org, Person p, Supplier<T> block) {
        SecurityContext before = SecurityContextHolder.getContext();
        try {
            return TenantContext.callAs(org, p.id(), () -> {
                UserDetails account = accounts.loadUserByUsername(p.email());
                Authentication auth = UsernamePasswordAuthenticationToken.authenticated(account.getUsername(), null, account.getAuthorities());
                SecurityContext mine = SecurityContextHolder.createEmptyContext();
                mine.setAuthentication(auth);
                SecurityContextHolder.setContext(mine);
                return block.get();
            });
        } finally {
            if (before.getAuthentication() == null) SecurityContextHolder.clearContext();
            else SecurityContextHolder.setContext(before);
        }
    }
}
