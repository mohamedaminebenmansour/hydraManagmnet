package tn.hydra.auth.support;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.core.MethodParameter;
import org.springframework.core.Ordered;
import org.springframework.http.MediaType;
import org.springframework.http.converter.ByteArrayHttpMessageConverter;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.ResourceHttpMessageConverter;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;
import tn.hydra.common.BusinessRuleException;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;

/**
 * T201 (PS4 to PS6): one door before every address, for the sessions of the support only. It is open until the hour, checked in the database at each call; it lets reading through,
 * notes what was read, and refuses the rest, whatever the role: writing, and everything that is a file.
 */
@ControllerAdvice
public class SupportDoor implements HandlerInterceptor, WebMvcConfigurer, ResponseBodyAdvice<Object> {

    private static final String LEAVE = "/api/auth/logout", NO_FILE = "Le support ne peut pas ouvrir les fichiers. Demandez-le au gérant.";

    private final JdbcTemplate jdbc;

    public SupportDoor(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    @Override
    public void addInterceptors(InterceptorRegistry all) { all.addInterceptor(this).addPathPatterns("/api/**").order(Ordered.HIGHEST_PRECEDENCE); }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        SupportVisit visit = visit(request);
        if (visit == null || request.getRequestURI().startsWith("/api/support/")) return true;
        List<Boolean> open = jdbc.queryForList("select closed_at is null and ends_at > now() from support_access where id = ? and org_id = ?", Boolean.class, visit.accessId(), visit.orgId());
        if (open.isEmpty() || !open.getFirst()) {
            request.getSession().invalidate();
            SecurityContextHolder.clearContext();
            return refuse(response, 401, "SUPPORT_ENDED", "L'accès du support est terminé.");
        }
        if (request.getRequestURI().equals(LEAVE)) return true;
        if (!request.getMethod().equals("GET")) return refuse(response, 403, "SUPPORT_READ_ONLY", "Le support lit, et ne change rien.");
        if (handler instanceof HandlerMethod m && streams(m)) return refuse(response, 403, "SUPPORT_NO_FILE", NO_FILE);
        String place = SupportPlaces.of(request.getRequestURI());
        if (place != null) jdbc.update("""
                insert into support_view (org_id, access_id, place) values (?, ?, ?) on conflict (access_id, place) do update set times = support_view.times + 1, last_at = now()
                """, visit.orgId(), visit.accessId(), place);
        return true;
    }

    private static boolean streams(HandlerMethod m) {
        return StreamingResponseBody.class.isAssignableFrom(m.getReturnType().getParameterType()) || m.getReturnType().getGenericParameterType().getTypeName().contains("StreamingResponseBody")
                || Arrays.asList(m.getMethod().getParameterTypes()).contains(HttpServletResponse.class);
    }

    /** A file is known by who writes it: no list of addresses to keep. */
    @Override
    public boolean supports(MethodParameter returned, Class<? extends HttpMessageConverter<?>> writer) {
        return ByteArrayHttpMessageConverter.class.isAssignableFrom(writer) || ResourceHttpMessageConverter.class.isAssignableFrom(writer);
    }

    @Override
    public Object beforeBodyWrite(Object body, MethodParameter returned, MediaType type, Class<? extends HttpMessageConverter<?>> writer, ServerHttpRequest request, ServerHttpResponse response) {
        if (request instanceof ServletServerHttpRequest r && visit(r.getServletRequest()) != null) throw new BusinessRuleException("SUPPORT_NO_FILE", NO_FILE);
        return body;
    }

    private static SupportVisit visit(HttpServletRequest request) {
        HttpSession session = request.getSession(false);
        return session != null && session.getAttribute(SupportVisit.SESSION_KEY) instanceof SupportVisit v ? v : null;
    }

    private static boolean refuse(HttpServletResponse response, int status, String code, String message) throws IOException {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":\"" + code + "\",\"message\":\"" + message + "\"}");
        return false;
    }
}
