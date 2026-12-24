package tn.hydra.audit;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import tn.hydra.support.ServerTest;
import tn.hydra.tenant.TenantContext;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** What a person types never makes the action fail because of the event log. Fake data only. */
class AuditTextTest extends ServerTest {

    @Autowired private EventLogService audit;
    @org.springframework.boot.test.web.server.LocalServerPort private int here;

    @Test
    void aReasonOnSeveralLines_isKept() {
        UUID gerant = company("SOC-A"), thing = UUID.randomUUID();
        TenantContext.runAs(org, gerant, () -> audit.logAs(org, gerant, "CASH_VOID", "test", thing, "{\"reason\":\"ligne 1\nligne 2\tfin\"}"));
        assertThat(jdbc.queryForObject("select details ->> 'reason' from event_log where entity_id = ?", String.class, thing)).isEqualTo("ligne 1 ligne 2 fin");
    }

    @Test
    void aWrongEmailWithAQuote_isAWrongPassword_notABreakdown() throws Exception {
        HttpRequest r = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + here + "/api/auth/login")).header("Content-Type", "application/json")
                .header("X-XSRF-TOKEN", "t").header("Cookie", "XSRF-TOKEN=t").POST(HttpRequest.BodyPublishers.ofString("{\"email\":\"a\\\"b\",\"password\":\"x\"}")).build();
        assertThat(HttpClient.newHttpClient().send(r, HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(401);
    }
}
