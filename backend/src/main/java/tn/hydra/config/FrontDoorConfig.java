package tn.hydra.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletRequestWrapper;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.filter.ForwardedHeaderFilter;

import java.io.IOException;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * T458: the address of who calls is the one that our front door writes (X-Forwarded-For, -Proto, -Host: deploy/real/web/Caddyfile).
 * The two other headers of this family are not written by it, so they say nothing here.
 */
@Configuration
public class FrontDoorConfig {

    private static final Set<String> NOT_OURS = Set.of("forwarded", "x-forwarded-prefix");

    @Bean
    FilterRegistrationBean<ForwardedHeaderFilter> frontDoor() {
        FilterRegistrationBean<ForwardedHeaderFilter> door = new FilterRegistrationBean<>(new FrontDoor());
        door.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return door;
    }

    static class FrontDoor extends ForwardedHeaderFilter {
        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
            super.doFilterInternal(new OurHeaders(request), response, chain);
        }
    }

    private static final class OurHeaders extends HttpServletRequestWrapper {
        OurHeaders(HttpServletRequest request) { super(request); }

        private static boolean ours(String name) { return !NOT_OURS.contains(name.toLowerCase(Locale.ROOT)); }

        @Override public String getHeader(String name) { return ours(name) ? super.getHeader(name) : null; }

        @Override public Enumeration<String> getHeaders(String name) { return ours(name) ? super.getHeaders(name) : Collections.emptyEnumeration(); }

        @Override public Enumeration<String> getHeaderNames() {
            List<String> names = Collections.list(super.getHeaderNames());
            return Collections.enumeration(names.stream().filter(OurHeaders::ours).toList());
        }
    }
}
