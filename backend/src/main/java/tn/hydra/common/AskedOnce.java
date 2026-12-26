package tn.hydra.common;

import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;
import java.util.function.Supplier;

/**
 * VI-8 (docs/modules/platform/vitesse.md): one page that needs the same heavy answer in several places asks it once. Only while ONE page is being read (a GET), for the person who reads it:
 * the answer dies with the page, so no amount is kept aside (VI-5). A request that writes always asks again, and so does what runs without a page (the clocks, the tests of a service).
 * The answer is shared inside the page: it must not be changed by who receives it.
 */
public final class AskedOnce {

    private AskedOnce() {}

    /** about: everything the answer depends on, the person first. */
    @SuppressWarnings("unchecked")
    public static <T> T inThisPage(Class<?> who, String question, List<?> about, Supplier<T> ask) {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes page) || !"GET".equals(page.getRequest().getMethod())) return ask.get();
        String key = AskedOnce.class.getName() + "|" + who.getName() + "|" + question + "|" + about;
        Object known = page.getAttribute(key, RequestAttributes.SCOPE_REQUEST);
        if (known == null) {
            known = ask.get();
            if (known != null) page.setAttribute(key, known, RequestAttributes.SCOPE_REQUEST);
        }
        return (T) known;
    }
}
