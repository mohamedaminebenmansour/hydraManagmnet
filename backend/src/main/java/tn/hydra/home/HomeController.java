package tn.hydra.home;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** T19 (D155): the home page in one request. Open to every signed-in person; {@link HomeQuery} gives each part by its right. */
@RestController
public class HomeController {

    private final HomeQuery query;

    public HomeController(HomeQuery query) {
        this.query = query;
    }

    @PreAuthorize("isAuthenticated()")
    @GetMapping("/api/home")
    public HomeQuery.Home home(Authentication auth) {
        return query.read(auth);
    }
}
