package tn.hydra.config;

import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.Ordered;
import org.springframework.core.env.ConfigurableEnvironment;

import java.time.ZoneId;
import java.util.TimeZone;

/**
 * D272: « today » is the day of the company, on every server. A server on the hour of London gave yesterday's date to a payment written between
 * midnight and 1 h in Tunis. Set before the database opens, because its connections take the same hour ({@code current_date}).
 * Setting: {@code hydra.time-zone}.
 */
public class CompanyTimeZone implements EnvironmentPostProcessor, Ordered {

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        TimeZone.setDefault(TimeZone.getTimeZone(ZoneId.of(environment.getProperty("hydra.time-zone", "Africa/Tunis"))));
    }

    /** After application.properties is read. */
    @Override
    public int getOrder() { return Ordered.LOWEST_PRECEDENCE; }
}
