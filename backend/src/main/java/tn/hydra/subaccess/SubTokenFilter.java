package tn.hydra.subaccess;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import tn.hydra.tenant.TenantContext;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

/** T381: « Authorization: Bearer … » of a subcontractor. Only the chain of {@code /api/sub/**} reads it: anywhere else this token is nothing. */
public class SubTokenFilter extends OncePerRequestFilter {

    private static final String BEARER = "Bearer ";
    private final SubTokens tokens;

    public SubTokenFilter(SubTokens tokens) { this.tokens = tokens; }

    public static boolean hasToken(HttpServletRequest request) {
        String header = request.getHeader(HttpHeaders.AUTHORIZATION);
        return header != null && header.startsWith(BEARER);
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        Optional<SubPerson> person = hasToken(request) ? tokens.read(request.getHeader(HttpHeaders.AUTHORIZATION).substring(BEARER.length()).trim()) : Optional.empty();
        if (person.isEmpty()) { chain.doFilter(request, response); return; }
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(person.get(), null, List.of(new SimpleGrantedAuthority(SubPerson.AUTHORITY))));
        SecurityContextHolder.setContext(context);
        // His company on every read, and no person of the office: the history says that HYDRA wrote it, the row says who.
        try {
            TenantContext.set(person.get().orgId(), null);
            chain.doFilter(request, response);
        } finally {
            TenantContext.clear();
        }
    }
}
