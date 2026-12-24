package tn.hydra.auth.phone;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/** T128: « Authorization: Bearer … » opens the call for the person of the phone. Without it the chain answers 401. */
public class PhoneTokenFilter extends OncePerRequestFilter {

    private static final String BEARER = "Bearer ";

    private final PhoneTokens phones;

    public PhoneTokenFilter(PhoneTokens phones) { this.phones = phones; }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (header != null && header.startsWith(BEARER)) {
            phones.read(header.substring(BEARER.length()).trim()).ifPresent(auth -> {
                SecurityContext context = SecurityContextHolder.createEmptyContext();
                context.setAuthentication(auth);
                SecurityContextHolder.setContext(context);
            });
        }
        chain.doFilter(request, response);
    }
}
