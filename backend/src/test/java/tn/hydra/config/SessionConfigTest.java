package tn.hydra.config;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.session.Session;
import org.springframework.session.SessionRepository;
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
        saveSameAttributeTwice(sessions);
    }

    /** Generic so the test only uses the public Session API (JdbcSession is not public). */
    private static <S extends Session> void saveSameAttributeTwice(SessionRepository<S> repo) {
        S created = repo.createSession();
        repo.save(created);
        String id = created.getId();
        try {
            // Both requests loaded the session before either one saved.
            S first = repo.findById(id);
            S second = repo.findById(id);
            first.setAttribute("HYDRA_TENANT", "first");
            second.setAttribute("HYDRA_TENANT", "second");

            repo.save(first);
            assertThatCode(() -> repo.save(second)).doesNotThrowAnyException();

            String saved = repo.findById(id).getAttribute("HYDRA_TENANT");
            assertThat(saved).isEqualTo("second");
        } finally {
            repo.deleteById(id);
        }
    }
}
