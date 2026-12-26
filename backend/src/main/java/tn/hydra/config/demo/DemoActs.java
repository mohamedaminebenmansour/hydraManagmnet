package tn.hydra.config.demo;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import tn.hydra.config.demo.DemoScenario.DemoContext;
import tn.hydra.tenant.TenantContext;

import java.math.BigDecimal;
import java.util.function.Function;
import java.util.function.Supplier;

/** Runs one act of a demo scenario as one person of the demo, with only the rights of that person. */
final class DemoActs {

    private DemoActs() {}

    static <T> T as(DemoContext ctx, String email, Function<Authentication, T> act) {
        Authentication auth = ctx.auth(email);
        SecurityContextHolder.getContext().setAuthentication(auth);
        try {
            Supplier<T> block = () -> act.apply(auth);
            return TenantContext.callAs(ctx.orgId(), ctx.userId(email), block);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    static BigDecimal n(String number) { return new BigDecimal(number); }
}
