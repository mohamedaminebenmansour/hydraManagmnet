package tn.hydra.common;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** VI-8: an answer is shared inside one page that is read, and nowhere else. */
class AskedOnceTest {

    private final AtomicInteger asked = new AtomicInteger();

    private int ask(Object... about) { return AskedOnce.inThisPage(AskedOnceTest.class, "money", List.of(about), asked::incrementAndGet); }

    private static void page(String method) { RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(new MockHttpServletRequest(method, "/api/home"))); }

    @AfterEach
    void leave() { RequestContextHolder.resetRequestAttributes(); }

    @Test
    void onePage_asksOnce_theNextPageAsksAgain() {
        page("GET");
        assertThat(ask("anna")).isEqualTo(1);
        assertThat(ask("anna")).isEqualTo(1);
        page("GET");
        assertThat(ask("anna")).as("an amount changed meanwhile is seen at the next opening").isEqualTo(2);
    }

    @Test
    void twoPeople_orTwoDays_neverShareAnAnswer() {
        page("GET");
        assertThat(ask("anna", 1)).isEqualTo(1);
        assertThat(ask("bruno", 1)).isEqualTo(2);
        assertThat(ask("anna", 2)).isEqualTo(3);
    }

    @Test
    void whoWrites_andWhatRunsWithoutAPage_alwaysAskAgain() {
        page("POST");
        assertThat(ask("anna")).isEqualTo(1);
        assertThat(ask("anna")).as("after a payment is written, the old amount must not come back").isEqualTo(2);
        RequestContextHolder.resetRequestAttributes();
        assertThat(ask("anna")).isEqualTo(3);
        assertThat(ask("anna")).isEqualTo(4);
    }
}
