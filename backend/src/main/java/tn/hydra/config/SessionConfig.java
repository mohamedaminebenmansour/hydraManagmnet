package tn.hydra.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.session.jdbc.PostgreSqlJdbcIndexedSessionRepositoryCustomizer;

/**
 * Session attributes are written with PostgreSQL "insert ... on conflict do update".
 *
 * <p>Right after login the front sends several requests at once. Each finds no cached
 * {@code HYDRA_TENANT} in the session yet (TenantContextFilter), sets it, and Spring Session
 * inserts it at the end of the request: every insert after the first failed on
 * {@code spring_session_attributes_pk} and that request answered 500. With the upsert the
 * last write wins, which is harmless here because every request writes the same value.
 */
@Configuration
public class SessionConfig {

    @Bean
    PostgreSqlJdbcIndexedSessionRepositoryCustomizer sessionAttributeUpsert() {
        return new PostgreSqlJdbcIndexedSessionRepositoryCustomizer();
    }
}
