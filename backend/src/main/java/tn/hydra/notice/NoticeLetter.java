package tn.hydra.notice;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;
import tn.hydra.home.HomeQuery;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** T81: what the morning e-mail says to one person. MM4: the lines and the numbers of « À faire », read by the home page itself. */
@Component
class NoticeLetter {

    /** lines empty: nothing waits, nothing is sent (MM3). */
    public record Letter(String subject, List<NoticeWords.Line> lines) {}

    private final HomeQuery home;
    private final String appUrl;
    private final String page = read();

    NoticeLetter(HomeQuery home, @Value("${hydra.app-url:http://localhost:4200}") String appUrl) {
        this.home = home;
        this.appUrl = appUrl;
    }

    Letter write(Authentication who) {
        List<HomeQuery.Line> waiting = home.read(who).lines();
        return new Letter(NoticeWords.subject(waiting), waiting.stream().map(NoticeWords::line).toList());
    }

    String html(Letter letter) {
        StringBuilder rows = new StringBuilder();
        for (NoticeWords.Line l : letter.lines()) {
            rows.append("<tr><td style=\"padding:10px 0;border-bottom:1px solid #e2e8f0;\">").append(HtmlUtils.htmlEscape(l.text(), "UTF-8"));
            if (!l.late().isEmpty()) rows.append(" <span style=\"color:#b91c1c;font-weight:bold;\">(").append(l.late()).append(")</span>");
            rows.append("</td><td style=\"padding:10px 0;border-bottom:1px solid #e2e8f0;text-align:right;font-weight:bold;font-size:17px;\">")
                    .append(l.count()).append("</td></tr>");
        }
        return page.replace("{{title}}", HtmlUtils.htmlEscape(letter.subject().substring("HYDRA : ".length()), "UTF-8"))
                .replace("{{rows}}", rows).replace("{{link}}", HtmlUtils.htmlEscape(appUrl, "UTF-8"));
    }

    private static String read() {
        try (InputStream in = new ClassPathResource("templates/mail/morning.html").getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
