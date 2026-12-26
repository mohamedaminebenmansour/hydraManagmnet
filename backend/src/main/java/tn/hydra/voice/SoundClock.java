package tn.hydra.voice;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/** T186: it only says « look now »; {@link SoundJob} decides. {@code HYDRA_JOBS=false} stops it, as for the e-mails (T81). */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "hydra.jobs", havingValue = "true", matchIfMissing = true)
class SoundClock {

    private static final Logger log = LoggerFactory.getLogger(SoundClock.class);

    private final SoundJob job;

    SoundClock(SoundJob job) { this.job = job; }

    @Scheduled(initialDelayString = "PT30S", fixedDelayString = "PT60S")
    void look() {
        try {
            job.turn();
        } catch (RuntimeException e) {
            log.error("[VOICE] this turn failed, next one in one minute", e);
        }
    }
}
