package tn.hydra.home;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** T19 (D155): the home page in one request. Open to every signed-in person; {@link HomeQuery} gives each part by its right. */
@RestController
public class HomeController {

    private final HomeQuery query;
    private final HomeFirst first;

    public HomeController(HomeQuery query, HomeFirst first) {
        this.first = first;
        this.query = query;
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/api/home")
    public HomeQuery.Home home(Authentication auth) {
        return query.read(auth);
    }

    /** T375: the first minute of who decides on the chantiers; empty for everybody else, and once it is done. */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/api/home/first")
    public HomeFirst.First first(Authentication auth) { return first.read(auth); }
}
