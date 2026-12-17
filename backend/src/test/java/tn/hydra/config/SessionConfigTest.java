package tn.hydra.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.session.jdbc.JdbcIndexedSessionRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * Two requests of the same session add the same attribute at the same time (what the front does
 * right after login). Without SessionConfig the second save failed on spring_session_attributes_pk.
 */
@SpringBootTest
class SessionConfigTest {

    @Autowired
    JdbcIndexedSessionRepository sessions;

    @Test
    void twoParallelRequestsCanAddTheSameSessionAttribute() {
        var created = sessions.createSession();
        sessions.save(created);
        String id = created.getId();
        try {
            // Both requests loaded the session before either one saved.
            var first = sessions.findById(id);
            var second = sessions.findById(id);
            first.setAttribute("HYDRA_TENANT", "first");
            second.setAttribute("HYDRA_TENANT", "second");

            sessions.save(first);
            assertThatCode(() -> sessions.save(second)).doesNotThrowAnyException();

            assertThat((String) sessions.findById(id).getAttribute("HYDRA_TENANT")).isEqualTo("second");
        } finally {
            sessions.deleteById(id);
        }
    }
}
