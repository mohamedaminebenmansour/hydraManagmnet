package tn.hydra.process.chain;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

import java.time.Instant;

/** It only says « look now »; {@link LateSteps} decides. {@code HYDRA_JOBS=false} stops it, as for the e-mails (T81). */
@Configuration
@EnableScheduling
@ConditionalOnProperty(name = "hydra.jobs", havingValue = "true", matchIfMissing = true)
class LateStepsClock {

    private static final Logger log = LoggerFactory.getLogger(LateStepsClock.class);

    private final LateSteps steps;

    LateStepsClock(LateSteps steps) {
        this.steps = steps;
    }

    @Scheduled(initialDelayString = "PT3M", fixedDelayString = "PT30M")
    void look() {
        try {
            steps.turn(Instant.now());
        } catch (RuntimeException e) {
            log.error("[LATE] this turn failed, next one in thirty minutes", e);
        }
    }
}
