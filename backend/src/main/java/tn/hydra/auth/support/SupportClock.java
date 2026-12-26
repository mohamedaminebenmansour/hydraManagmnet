package tn.hydra.auth.support;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import tn.hydra.tenant.TenantContext;

import java.util.UUID;

/** T201 (PS6): writes « fermé tout seul » in the history. It closes nothing that was not shut: {@link SupportDoor} looks at the hour at each call. */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "hydra.jobs", havingValue = "true", matchIfMissing = true)
class SupportClock {

    private static final Logger log = LoggerFactory.getLogger(SupportClock.class);

    /** Owner connection: only to list the companies with something to do (docs/core/DB-ROLES.md). */
    private final JdbcTemplate system;
    private final SupportAccess access;

    SupportClock(@Qualifier("system") JdbcTemplate system, SupportAccess access) {
        this.system = system;
        this.access = access;
    }

    @Scheduled(initialDelayString = "PT40S", fixedDelayString = "PT60S")
    void look() {
        try {
            for (UUID org : system.queryForList("select org_id from support_access where closed_at is null and ends_at <= now()", UUID.class)) TenantContext.runAs(org, null, () -> access.closeEnded(org));
        } catch (RuntimeException e) {
            log.error("[SUPPORT] this turn failed, next one in one minute", e);
        }
    }
}
