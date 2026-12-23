package tn.hydra.notice;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * T81 (docs/modules/platform/mail-du-matin.md §3).
 *   GET, PUT /api/notices/settings   the company: on or off, at what hour (the gérant)
 *   GET, PUT /api/notices/mine       me: I want it or not
 *   GET      /api/notices/example    what I would receive now
 *   POST     /api/notices/example    the same, sent to me only (the gérant); ?monday=true: the Monday report
 */
@RestController
@RequestMapping("/api/notices")
public class NoticeController {

    private final NoticeService notices;

    public NoticeController(NoticeService notices) {
        this.notices = notices;
    }

    @GetMapping("/settings")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    public NoticeService.Settings settings(Authentication auth) {
        return notices.settings(auth);
    }

    @PutMapping("/settings")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    public NoticeService.Settings change(@RequestBody NoticeService.Change body, Authentication auth) {
        return notices.change(auth, body);
    }

    @GetMapping("/mine")
    @PreAuthorize("isAuthenticated()")
    public NoticeService.Mine mine(Authentication auth) {
        return notices.mine(auth);
    }

    @PutMapping("/mine")
    @PreAuthorize("isAuthenticated()")
    public NoticeService.Mine choose(@RequestBody NoticeService.MyChoice body, Authentication auth) {
        return notices.choose(auth, body);
    }

    @GetMapping("/example")
    @PreAuthorize("isAuthenticated()")
    public NoticeService.Example example(Authentication auth) {
        return notices.example(auth);
    }

    @PostMapping("/example")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    public void sendExample(@RequestParam(defaultValue = "false") boolean monday, Authentication auth) {
        notices.sendExample(auth, monday);
    }
}
