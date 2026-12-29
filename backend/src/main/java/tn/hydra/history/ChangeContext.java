package tn.hydra.history;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;

/**
 * F3 (TRA-01): tells the database history (change_log, V61) where the changes of the current
 * transaction come from and why. Settings are transaction-local ({@code set_config(…, true)}):
 * they disappear at commit or rollback, so they never leak to the next request.
 * Without a call, changes made by the app are recorded with origin API (logged-in user) or SYSTEM.
 */
@Component
public class ChangeContext {

    private final JdbcTemplate jdbc;

    public ChangeContext(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** The changes of the current transaction come from an import (Excel, JSON…). */
    public void asImport() {
        set("app.origin", "IMPORT");
    }

    /** Free text kept with every change of the current transaction (e.g. a cancellation reason). */
    public void reason(String reason) {
        set("app.reason", reason == null ? "" : reason);
    }

    /** The fact was noted at this hour, on a phone without network: a chantier closed since still takes it (T306, FC4). */
    public void notedAt(Instant at) {
        set("hydra.noted_at", at == null ? "" : at.toString());
    }

    private void set(String key, String value) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("ChangeContext needs an active transaction (" + key + ")");
        }
        jdbc.queryForObject("select set_config(?, ?, true)", String.class, key, value);
    }
}
