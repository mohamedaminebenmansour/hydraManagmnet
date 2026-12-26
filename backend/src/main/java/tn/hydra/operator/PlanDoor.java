package tn.hydra.operator;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.io.IOException;
import java.util.regex.Pattern;

/**
 * T205 (AB4, AB5): one door before every address. A company whose time is over writes nothing, whatever the address: an address added tomorrow is behind the door by itself.
 * What stays open is written here: signing in and out, the safety of the accounts, and taking the data away.
 */
@Component
public class PlanDoor implements HandlerInterceptor, WebMvcConfigurer {

    static final Pattern STAYS_OPEN = Pattern.compile("/api/(auth/.*|me/second-step(/.*)?|me/sessions/revoke-others|second-step/people/[^/]+/reset|phones/[^/]+/stop|mobile/sign-out"
            + "|users/[^/]+/(deactivate|reset-password|send-reset-link)|company/takeout(/.*)?|company/support(/.*)?|support/.*)");

    private static final String SAID = "HYDRA est en lecture seule pour votre entreprise : tout se lit et s'exporte, rien ne s'enregistre. Votre gérant sait pourquoi.";

    private final CompanyPlan plan;

    public PlanDoor(CompanyPlan plan) { this.plan = plan; }

    @Override
    public void addInterceptors(InterceptorRegistry all) { all.addInterceptor(this).addPathPatterns("/api/**").order(Ordered.HIGHEST_PRECEDENCE + 1); }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        String method = request.getMethod(), path = request.getRequestURI();
        if (method.equals("GET") || method.equals("HEAD") || method.equals("OPTIONS") || STAYS_OPEN.matcher(path).matches() || plan.writes()) return true;
        // 503 for a phone: it keeps what was said and sends it again later. Any other refusal would lose it (AB5).
        response.setStatus(path.startsWith("/api/mobile/") ? 503 : 403);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write("{\"code\":\"COMPANY_READ_ONLY\",\"message\":\"" + SAID + "\"}");
        return false;
    }
}
