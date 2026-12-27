package tn.hydra.find;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** T242: the box « Chercher » of every page. Open to every signed-in person: each kind of record asks its own right. */
@RestController
@RequestMapping("/api/find")
public class FindController {

    private final RecordFinder finder;

    public FindController(RecordFinder finder) {
        this.finder = finder;
    }

    @GetMapping
    @PreAuthorize("isAuthenticated()")
    public List<RecordFinder.Hit> find(@RequestParam String q, Authentication auth) {
        return finder.find(auth, q);
    }
}
