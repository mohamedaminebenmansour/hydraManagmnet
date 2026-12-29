package tn.hydra.user;

import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import tn.hydra.history.Editions;
import tn.hydra.common.BusinessRuleException;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/users")
public class UserController {

    private final UserService service;
    private final NewPerson newPerson;

    private final DepartureService departures;
    private final Editions editions;

    public UserController(UserService service, DepartureService departures, Editions editions, NewPerson newPerson) {
        this.newPerson = newPerson;
        this.editions = editions;
        this.departures = departures;
        this.service = service;
    }

    public record CreateUserRequest(String fullName, String email, String password,
                                    List<String> roleCodes, String overrideReason,
                                    Boolean sendInvitation, String phone, String jobTitle) {}
    public record ChangePasswordRequest(String oldPassword, String newPassword) {}
    public record ResetPasswordRequest(String newPassword) {}
    public record UpdateUserRequest(String fullName, String password) {}
    public record UpdateRolesRequest(List<String> roleCodes, String overrideReason) {}
    public record DeactivateRequest(Boolean cutNow) {}
    public record AbsenceRequest(LocalDate absentUntil) {}

    @GetMapping
    @PreAuthorize("hasAnyAuthority('PERM_USER_CREATE','PERM_USER_UPDATE','PERM_ROLE_ASSIGN')")
    public List<UserService.UserResponse> list(Authentication auth) {
        return service.listUsers(auth);
    }

    /** T222: the same list in Excel. */
    @GetMapping("/export")
    @PreAuthorize("hasAnyAuthority('PERM_USER_CREATE','PERM_USER_UPDATE','PERM_ROLE_ASSIGN')")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) String q, @RequestParam(required = false) String status, @RequestParam(required = false) String project,
                                         @RequestParam(required = false) String role, Authentication auth) {
        return tn.hydra.common.ExcelTable.file("utilisateurs.xlsx", PeopleExcel.of(service.listUsers(auth), q, status, project, role));
    }

    /** T79: one account, as it is now, before it is changed. */
    @GetMapping("/{id}")
    @PreAuthorize("hasAnyAuthority('PERM_USER_CREATE','PERM_USER_UPDATE','PERM_ROLE_ASSIGN')")
    public UserService.UserResponse one(@PathVariable UUID id, Authentication auth) {
        return editions.read(Editions.Kind.USER, id, () -> service.listUsers(auth).stream().filter(u -> u.id().equals(id)).findFirst()
                .orElseThrow(() -> new tn.hydra.exception.ResourceNotFoundException("USER_NOT_FOUND", "Compte introuvable.")));
    }

    // Lightweight active-user picker so field users holding TICKET_WRITE can
    // assign tickets without needing USER_CREATE (GET /api/users stays restricted).
    @GetMapping("/options")
    @PreAuthorize("hasAnyAuthority('PERM_TICKET_WRITE','PERM_TICKET_ASSIGN','PERM_USER_CREATE','PERM_PROJECT_ASSIGN','PERM_FOLDER_MANAGE','PERM_PROJECT_WRITE','PERM_CASH_POT_MANAGE')")
    public List<UserService.UserOption> options(Authentication auth) {
        return service.userOptions(auth);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('PERM_USER_UPDATE')")
    public UserService.UserResponse update(@PathVariable UUID id, @RequestBody UpdateUserRequest body,
                                           Authentication auth) {
        return editions.save(Editions.Kind.USER, id, () -> service.updateUser(auth, id, body.fullName(), body.password()));
    }

    @PutMapping("/{id}/roles")
    @PreAuthorize("hasAuthority('PERM_ROLE_ASSIGN')")
    public UserService.UserResponse updateRoles(@PathVariable UUID id, @RequestBody UpdateRolesRequest body,
                                                Authentication auth) {
        return editions.save(Editions.Kind.USER, id, () -> service.updateUserRoles(auth, id, body.roleCodes(), body.overrideReason()));
    }

    @PostMapping
    @PreAuthorize("hasAuthority('PERM_USER_CREATE')")
    public UserService.UserResponse create(@RequestBody CreateUserRequest body, Authentication auth) {
        return newPerson.create(auth, body.fullName(), body.email(),
                body.password(), body.roleCodes(), body.overrideReason(),
                Boolean.TRUE.equals(body.sendInvitation()), body.phone(), body.jobTitle());
    }

    /** T37 A11: the company money this person still holds, before the account is closed. */
    @GetMapping("/{id}/held")
    @PreAuthorize("hasAuthority('PERM_USER_DEACTIVATE')")
    public List<tn.hydra.cash.count.HeldMoney.Item> held(@PathVariable UUID id, Authentication auth) {
        return departures.held(auth, id);
    }

    @PostMapping("/{id}/deactivate")
    @PreAuthorize("hasAuthority('PERM_USER_DEACTIVATE')")
    public ResponseEntity<?> deactivate(@PathVariable UUID id, @RequestBody(required = false) DeactivateRequest body, Authentication auth) {
        departures.deactivate(auth, id, body != null && Boolean.TRUE.equals(body.cutNow()));
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{id}/reactivate")
    @PreAuthorize("hasAuthority('PERM_USER_DEACTIVATE')")
    public ResponseEntity<?> reactivate(@PathVariable UUID id, Authentication auth) {
        service.reactivateUser(auth, id);
        return ResponseEntity.ok().build();
    }

    // Alias: the Angular front calls /activate, the service already knows /reactivate.
    @PostMapping("/{id}/activate")
    @PreAuthorize("hasAuthority('PERM_USER_DEACTIVATE')")
    public ResponseEntity<?> activate(@PathVariable UUID id, Authentication auth) {
        service.reactivateUser(auth, id);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{id}/reset-password")
    @PreAuthorize("hasAuthority('PERM_USER_UPDATE')")
    public ResponseEntity<?> resetPassword(@PathVariable UUID id,
                                           @RequestBody ResetPasswordRequest body,
                                           Authentication auth) {
        String tempPw = service.resetPassword(auth, id, body.newPassword());
        if (tempPw != null) {
            return ResponseEntity.ok(java.util.Map.of("temporaryPassword", tempPw));
        }
        return ResponseEntity.ok().build();
    }

    /** POST /api/users/{id}/send-reset-link — admin-triggered RESET email (U2). */
    @PostMapping("/{id}/send-reset-link")
    @PreAuthorize("hasAuthority('PERM_USER_UPDATE')")
    public ResponseEntity<?> sendResetLink(@PathVariable UUID id, Authentication auth) {
        service.sendResetLink(auth, id);
        return ResponseEntity.ok().build();
    }

    /** POST /api/users/{id}/resend-invitation — resend the INVITE email for a PENDING user (U2). */
    @PostMapping("/{id}/resend-invitation")
    @PreAuthorize("hasAuthority('PERM_USER_UPDATE')")
    public ResponseEntity<?> resendInvitation(@PathVariable UUID id, Authentication auth) {
        service.resendInvitation(auth, id);
        return ResponseEntity.ok().build();
    }

    /** PUT /api/users/{id}/absence — set or clear the absence (absentUntil = null
     * ends the absence). Allowed for the org owner, or the user for himself.
     */
    @PreAuthorize("isAuthenticated()")
    @PutMapping("/{id}/absence")
    public ResponseEntity<?> setAbsence(@PathVariable UUID id, @RequestBody AbsenceRequest body,
                                          Authentication auth) {
        service.setAbsence(auth, id, body.absentUntil());
        return ResponseEntity.ok().build();
    }

    // ── U4: admin reads ────────────────────────────────────────────────

    /** GET /api/users/{id}/activity?limit=20 — last audit events of that user. */
    @GetMapping("/{id}/activity")
    @PreAuthorize("hasAnyAuthority('PERM_USER_CREATE','PERM_USER_UPDATE')")
    public List<UserService.ActivityEntry> activity(@PathVariable UUID id,
                                                     @RequestParam(value = "limit", required = false, defaultValue = "20") int limit,
                                                     Authentication auth) {
        return service.activity(auth, id, limit);
    }

    /** GET /api/users/summary — counters for the header. */
    @GetMapping("/summary")
    @PreAuthorize("hasAnyAuthority('PERM_USER_CREATE','PERM_USER_UPDATE','PERM_ROLE_ASSIGN')")
    public UserService.UserSummary summary(Authentication auth) {
        return service.summary(auth);
    }
}
