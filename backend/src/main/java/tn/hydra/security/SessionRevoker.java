package tn.hydra.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class SessionRevoker {

    private final JdbcTemplate jdbc;

    public SessionRevoker(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Kills every active session of this person. They are logged out instantly, everywhere. */
    public void revokeAllFor(String email) {
        jdbc.update("delete from spring_session where principal_name = ?", email);
        silence(email);
    }

    /** Like {@link #revokeAllFor} but keeps one session alive (the caller's own). */
    public void revokeAllExcept(String email, String keepSessionId) {
        jdbc.update("delete from spring_session where principal_name = ? and session_id <> ?",
                email, keepSessionId);
        silence(email);
    }

    /** T184: a device whose session is ended is told nothing more. The one that stays signed in says its yes again by itself. */
    private void silence(String email) {
        jdbc.update("delete from push_device where user_id in (select id from app_user where email = ?)", email);
    }
}
