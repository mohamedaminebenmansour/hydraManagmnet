package tn.hydra.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * F5 (BE-12, SEC-02): every endpoint is checked by a permission. A new endpoint without
 * {@code @PreAuthorize} — or one that checks a role name with {@code hasRole(} — fails the build.
 * The public endpoints (login, password reset, health) are listed here by name, on purpose.
 */
class EndpointPermissionTest {

    /** Class#method that need no login (SecurityConfig permitAll). */
    private static final Set<String> PUBLIC = Set.of(
            "AuthController#login",
            "AuthController#loginCode",
            "AuthController#passwordPolicy",
            "AuthController#mailStatus",
            "PhoneController#signIn",
            "SubDoorController#signIn",
            "SupportSignIn#enter",
            "PasswordResetController#forgotPassword",
            "PasswordResetController#check",
            "PasswordResetController#resetPassword",
            "HealthController#health");

    /** Class#method checked inside the service from the Authentication argument (owner only), by name on purpose. */
    private static final Set<String> CHECKED_IN_SERVICE = Set.of(
            "SystemStorageController#storage",
            "DomainEventController#list");

    private static List<Class<?>> controllers() throws ClassNotFoundException {
        var scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        List<Class<?>> found = new ArrayList<>();
        for (BeanDefinition bd : scanner.findCandidateComponents("tn.hydra")) {
            found.add(Class.forName(bd.getBeanClassName()));
        }
        return found;
    }

    @Test
    void everyEndpointHasAPermission_andNoneChecksARoleName() throws Exception {
        List<Class<?>> classes = controllers();
        assertThat(classes).hasSizeGreaterThan(20);

        List<String> missing = new ArrayList<>();
        List<String> roleName = new ArrayList<>();
        int endpoints = 0;
        for (Class<?> c : classes) {
            PreAuthorize onClass = AnnotatedElementUtils.findMergedAnnotation(c, PreAuthorize.class);
            for (Method m : c.getDeclaredMethods()) {
                if (!AnnotatedElementUtils.hasAnnotation(m, RequestMapping.class)) continue;
                endpoints++;
                String name = c.getSimpleName() + "#" + m.getName();
                PreAuthorize rule = AnnotatedElementUtils.findMergedAnnotation(m, PreAuthorize.class);
                if (rule == null) rule = onClass;
                if (rule == null) {
                    if (!PUBLIC.contains(name) && !CHECKED_IN_SERVICE.contains(name)) missing.add(name);
                } else if (rule.value().contains("hasRole(")) {
                    roleName.add(name + " → " + rule.value());
                }
            }
        }
        assertThat(endpoints).isGreaterThan(150);
        assertThat(missing).as("endpoints without @PreAuthorize (add one, or list it in PUBLIC)").isEmpty();
        assertThat(roleName).as("checks by role name (BE-12: check a permission)").isEmpty();
    }
}
