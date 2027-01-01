package tn.hydra.modules;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import tn.hydra.tenant.TenantContext;

import java.io.IOException;
import java.util.UUID;

/**
 * T411 (modules.md MO2): the door of a module that is off. Its rights leave the person for this call only, so the menu, the pages and the phone follow, and each address of it is refused.
 * The session keeps the full rights: on again, nobody signs in again.
 */
public class ModuleDoor extends OncePerRequestFilter {

    private final Modules modules;

    public ModuleDoor(Modules modules) { this.modules = modules; }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException {
        UUID org = TenantContext.orgId();
        Modules.Off off = org == null ? Modules.Off.NOTHING : modules.off(org);
        if (!off.any()) { chain.doFilter(request, response); return; }
        if (request.getRequestURI().startsWith("/api/mobile/media/")) { chain.doFilter(request, response); return; }   // the photo of an entry already here is never lost
        HydraModule door = HydraModule.of(request.getRequestURI());
        if (door != null && off.modules().contains(door.name())) { refuse(response, door); return; }
        Authentication now = SecurityContextHolder.getContext().getAuthentication();
        SecurityContext less = SecurityContextHolder.createEmptyContext();
        less.setAuthentication(now.toBuilder().authorities(all -> all.removeIf(a -> off.authorities().contains(a.getAuthority()))).build());
        SecurityContextHolder.setContext(less);
        chain.doFilter(request, response);
    }

    static String says(HydraModule m) { return "Votre entreprise n'utilise pas « " + m.label + " ». Rien n'est effacé : le gérant peut le remettre dans « Entreprise »."; }

    private static void refuse(HttpServletResponse response, HydraModule m) throws IOException {
        response.setStatus(HttpServletResponse.SC_FORBIDDEN);
        response.setContentType("application/json");
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("{\"code\":\"MODULE_OFF\",\"message\":\"" + says(m) + "\"}");
    }
}
