package tn.hydra.notice.push;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Instant;

/** T184, PT6: it only says « look now »; {@link PushJob} decides. {@code HYDRA_JOBS=false} stops it, as for the e-mails (T81). */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "hydra.jobs", havingValue = "true", matchIfMissing = true)
class PushClock {

    private static final Logger log = LoggerFactory.getLogger(PushClock.class);

    private final PushJob job;

    PushClock(PushJob job) { this.job = job; }

    @Scheduled(initialDelayString = "PT20S", fixedDelayString = "PT20S")
    void look() {
        try {
            job.turn(Instant.now());
        } catch (RuntimeException e) {
            log.error("[PUSH] this turn failed, next one in twenty seconds", e);
        }
    }
}
