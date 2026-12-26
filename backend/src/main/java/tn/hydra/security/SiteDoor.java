package tn.hydra.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import tn.hydra.exception.ResourceNotFoundException;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * T188 (MP3): one door for every address that names a chantier (« {projectId} », or « /api/projects/{id} »): the permission AND this chantier.
 * Before it, each class checked the chantier alone, and those of the bordereau and the ouvrages forgot it: a chef de projet could change the bordereau of a chantier of
 * a colleague. Whoever has no permission at all is left to @PreAuthorize (403); the chantier of somebody else is « introuvable » (404), never « interdit ».
 */
@Component
public class SiteDoor implements HandlerInterceptor, WebMvcConfigurer {

    private static final Pattern PERMISSION = Pattern.compile("'PERM_(\\w+)'");

    private final JdbcTemplate jdbc;

    public SiteDoor(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void addInterceptors(InterceptorRegistry all) { all.addInterceptor(this).addPathPatterns("/api/**"); }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        UUID project = project(request);
        Authentication who = SecurityContextHolder.getContext().getAuthentication();
        if (project == null || who == null || !(handler instanceof HandlerMethod method)) return true;
        List<String> asked = asked(method);
        Set<String> has = who.getAuthorities().stream().map(GrantedAuthority::getAuthority).collect(Collectors.toSet());
        List<String> held = asked.stream().filter(p -> has.contains("PERM_" + p)).toList();
        if (held.isEmpty() && !asked.isEmpty()) return true;
        Boolean open = jdbc.queryForObject("""
                select exists (select 1 from project p join app_user u on u.org_id = p.org_id
                                where p.id = ? and u.email = ?
                                  and (u.is_owner or exists (select 1 from project_member m where m.project_id = p.id and m.user_id = u.id)
                                       or exists (select 1 from user_role ur join role r on r.id = ur.role_id and r.scope_type = 'ALL' left join role_permission rp on rp.role_id = r.id
                                                   where ur.user_id = u.id and (rp.permission_id = any (?) or ?))))
                """, Boolean.class, project, who.getName(), held.toArray(String[]::new), asked.isEmpty());
        if (!Boolean.TRUE.equals(open)) throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
        return true;
    }

    /** The chantier the address names; what is not an id is left to Spring, which says so. */
    private static UUID project(HttpServletRequest request) {
        if (!(request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE) instanceof Map<?, ?> parts)) return null;
        Object pattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        Object id = parts.get("projectId") != null ? parts.get("projectId") : pattern != null && pattern.toString().startsWith("/api/projects/{id}") ? parts.get("id") : null;
        try {
            return id == null ? null : UUID.fromString(id.toString());
        } catch (IllegalArgumentException notAnId) {
            return null;
        }
    }

    private static List<String> asked(HandlerMethod method) {
        PreAuthorize rule = AnnotatedElementUtils.findMergedAnnotation(method.getMethod(), PreAuthorize.class);
        if (rule == null) rule = AnnotatedElementUtils.findMergedAnnotation(method.getBeanType(), PreAuthorize.class);
        return rule == null ? List.of() : PERMISSION.matcher(rule.value()).results().map((MatchResult m) -> m.group(1)).distinct().toList();
    }
}
