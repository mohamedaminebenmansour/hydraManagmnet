package tn.hydra.notice;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Instant;

/** T81: the clock of HYDRA. It only says « look now »; {@link NoticeJob} decides. {@code HYDRA_JOBS=false} stops it. */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "hydra.jobs", havingValue = "true", matchIfMissing = true)
class NoticeClock {

    private static final Logger log = LoggerFactory.getLogger(NoticeClock.class);

    private final NoticeJob job;

    NoticeClock(NoticeJob job) {
        this.job = job;
    }

    @Scheduled(initialDelayString = "PT1M", fixedDelayString = "PT5M")
    void look() {
        try {
            job.turn(Instant.now());
        } catch (RuntimeException e) {
            log.error("[NOTICE] this turn failed, next one in five minutes", e);
        }
    }
}
