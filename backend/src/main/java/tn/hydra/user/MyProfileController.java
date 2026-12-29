package tn.hydra.user;

import org.springframework.security.access.prepost.PreAuthorize;
import jakarta.servlet.http.HttpSession;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tn.hydra.auth.second.SecondStepService;
import tn.hydra.security.SessionRevoker;

import java.time.LocalDate;
import java.util.Map;

/**
 * My profile endpoints (U1): any authenticated user can read/update his own
 * profile, set his absence, and revoke his other sessions.
 */
@RestController
@RequestMapping("/api/me")
public class MyProfileController {

    private final UserService users;
    private final SessionRevoker sessions;
    private final SecondStepService steps;
    private final RightsGivers givers;

    public MyProfileController(UserService users, SessionRevoker sessions, SecondStepService steps, RightsGivers givers) {
        this.users = users;
        this.sessions = sessions;
        this.steps = steps;
        this.givers = givers;
    }

    /** GET /api/me/profile — full profile (name, email, phone, jobTitle, roles, projects, absence). */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/profile")
    public ResponseEntity<Map<String, Object>> profile(Authentication auth) {
        return ResponseEntity.ok(users.myProfile(auth));
    }

    public record UpdateProfileRequest(String fullName, String phone, String jobTitle) {}

    /** PUT /api/me/profile — update fullName/phone/jobTitle. Email cannot be changed. */
    @PreAuthorize("isAuthenticated()")
    @PutMapping("/profile")
    public ResponseEntity<Map<String, Object>> updateProfile(@RequestBody UpdateProfileRequest body,
                                                              Authentication auth) {
        return ResponseEntity.ok(users.updateMyProfile(auth, body.fullName(), body.phone(), body.jobTitle()));
    }

    /** GET /api/me/ask-rights — T320: the people who can give me a right, by name. */
    @PreAuthorize("isAuthenticated()")
    @GetMapping("/ask-rights")
    public java.util.List<String> askRights(Authentication auth) { return givers.names(auth); }

    public record AbsenceRequest(LocalDate absentUntil) {}

    /** PUT /api/me/absence — set or clear my own absence (reuses the existing service rules). */
    @PreAuthorize("isAuthenticated()")
    @PutMapping("/absence")
    public ResponseEntity<?> absence(@RequestBody AbsenceRequest body, Authentication auth) {
        // self-absence: the service allows the user to set his own absence
        users.setAbsence(auth, users.findMyId(auth), body.absentUntil());
        return ResponseEntity.ok().build();
    }

    /** POST /api/me/sessions/revoke-others — revoke all my sessions except the current one. */
    @PreAuthorize("isAuthenticated()")
    @PostMapping("/sessions/revoke-others")
    public ResponseEntity<?> revokeOthers(Authentication auth, HttpSession session) {
        sessions.revokeAllExcept(users.findMyEmail(auth), session.getId());
        steps.forgetDevices(auth);
        return ResponseEntity.ok().build();
    }
}
