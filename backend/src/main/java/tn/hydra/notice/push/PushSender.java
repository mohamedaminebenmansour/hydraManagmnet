package tn.hydra.notice.push;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.GeneralSecurityException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * Gives one notice to the service of one browser. The address comes from a browser, so from anybody: only the known services, only https, no redirection.
 * <p>{@code hydra.push.instead} (empty on a real server): every notice goes there, with the true address in « X-Push-To ». For the tests and the scenarios: nothing reaches a real service.
 */
@Component
class PushSender {

    enum Result { SENT, GONE, FAILED }

    private static final Logger log = LoggerFactory.getLogger(PushSender.class);
    /** A phone switched off is told later, but not of yesterday. */
    private static final Duration KEPT = Duration.ofHours(4), PATIENCE = Duration.ofSeconds(10);

    private final PushKeys keys;
    private final List<String> services;
    private final String contact, instead;
    private final HttpClient http = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).connectTimeout(PATIENCE).build();

    PushSender(PushKeys keys, @Value("${hydra.push.services}") List<String> services, @Value("${hydra.push.contact}") String contact, @Value("${hydra.push.instead:}") String instead) {
        this.keys = keys;
        this.services = services.stream().map(String::trim).filter(s -> !s.isEmpty()).toList();
        this.contact = contact;
        this.instead = instead;
        if (!instead.isBlank()) log.warn("[PUSH] every notice goes to {} and to no real service: never on a real server", instead);
    }

    /** « fcm.googleapis.com » accepts that host; « .notify.windows.com » accepts what ends so. */
    boolean known(String endpoint) {
        try {
            URI u = new URI(endpoint);
            String host = u.getHost() == null ? "" : u.getHost().toLowerCase(Locale.ROOT);
            return "https".equals(u.getScheme()) && u.getRawUserInfo() == null && u.getRawFragment() == null && (u.getPort() == -1 || u.getPort() == 443)
                    && services.stream().anyMatch(s -> s.startsWith(".") ? host.endsWith(s) && host.length() > s.length() : host.equals(s));
        } catch (URISyntaxException e) {
            return false;
        }
    }

    Result send(String endpoint, String p256dh, String auth, String words, boolean urgent) {
        if (!keys.ready() || !known(endpoint)) return Result.FAILED;
        URI to = URI.create(endpoint);
        try {
            HttpRequest.Builder r = HttpRequest.newBuilder(instead.isBlank() ? to : URI.create(instead)).timeout(PATIENCE)
                    .header("TTL", String.valueOf(KEPT.toSeconds())).header("Urgency", urgent ? "high" : "normal").header("Topic", "hydra")
                    .header("Content-Encoding", "aes128gcm").header("Content-Type", "application/octet-stream")
                    .header("Authorization", keys.signature("https://" + to.getHost(), contact, Instant.now()))
                    .POST(HttpRequest.BodyPublishers.ofByteArray(PushEnvelope.close(words, p256dh, auth)));
            if (!instead.isBlank()) r.header("X-Push-To", endpoint);
            int code = http.send(r.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
            if (code / 100 == 2) return Result.SENT;
            if (code == 404 || code == 410) return Result.GONE;
            log.warn("[PUSH] {} answered {}", to.getHost(), code);
        } catch (IOException | GeneralSecurityException | IllegalArgumentException e) {
            log.warn("[PUSH] {} not reached: {}", to.getHost(), e.toString());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        return Result.FAILED;
    }
}
