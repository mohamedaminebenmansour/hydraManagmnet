package tn.hydra.cash.alert;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;

import java.sql.Date;
import java.time.LocalDate;
import java.util.UUID;

/** AL6: an alert is postponed with a date and a reason, never deleted. Everyone who sees the account reads who did it and why. */
@Service
public class AlertSnooze {

    /** until null: take it up again. */
    public record Ask(AlertKind code, UUID subject, LocalDate until, String reason) {}

    private static final int MAX_DAYS = 60;

    private final JdbcTemplate jdbc;
    private final AlertQuery alerts;

    public AlertSnooze(JdbcTemplate jdbc, AlertQuery alerts) {
        this.jdbc = jdbc;
        this.alerts = alerts;
    }

    @Transactional
    public void set(Authentication auth, Ask a) {
        AlertQuery.State state = alerts.state(auth);
        AlertQuery.Alert alert = state.alerts().stream().filter(x -> x.code() == a.code() && x.subject().equals(a.subject())).findFirst()
                .orElseThrow(() -> new ResourceNotFoundException("ALERT_GONE", "Cette alerte n'existe plus : elle est réglée."));
        if (!state.canSnooze() && !alert.mine()) throw new AccessDeniedException("Not responsible for this alert");
        LocalDate today = LocalDate.now(AlertQuery.TUNIS);
        UUID org = alerts.me(auth).getOrgId(), me = alerts.me(auth).getId();
        if (a.until() == null) {
            jdbc.update("update money_alert_snooze set until_date = ?, created_by = ?, created_at = now() where org_id = ? and code = ? and subject_id = ?",
                    Date.valueOf(today), me, org, a.code().name(), a.subject());
            return;
        }
        if (!a.until().isAfter(today) || a.until().isAfter(today.plusDays(MAX_DAYS))) {
            throw new BadRequestException("SNOOZE_DATE_INVALID", "Choisissez une date entre demain et dans " + MAX_DAYS + " jours.");
        }
        if (a.reason() == null || a.reason().trim().length() < 3 || a.reason().length() > 300) {
            throw new BadRequestException("SNOOZE_REASON_REQUIRED", "Écrivez pourquoi vous reportez cette alerte.");
        }
        jdbc.update("""
                insert into money_alert_snooze (org_id, code, subject_id, until_date, reason, amount, created_by) values (?, ?, ?, ?, ?, ?, ?)
                on conflict (org_id, code, subject_id) do update set until_date = excluded.until_date, reason = excluded.reason, amount = excluded.amount,
                       created_by = excluded.created_by, created_at = now()
                """, org, a.code().name(), a.subject(), Date.valueOf(a.until()), a.reason().trim(), alert.amount(), me);
    }
}
