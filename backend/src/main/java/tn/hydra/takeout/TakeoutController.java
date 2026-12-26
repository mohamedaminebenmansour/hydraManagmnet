package tn.hydra.takeout;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.auth.LoginRateLimiter;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.security.OwnerDoor;
import tn.hydra.user.AppUser;

import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;

/** T201: « Entreprise > Mes données ». The right opens the page; the service lets only the gérant through (PA1). */
@RestController
@RequestMapping("/api/company/takeout")
@PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
public class TakeoutController {

    private final TakeoutService service;
    private final OwnerDoor door;
    private final PasswordEncoder encoder;
    private final LoginRateLimiter limiter;

    TakeoutController(TakeoutService service, OwnerDoor door, PasswordEncoder encoder, LoginRateLimiter limiter) {
        this.service = service;
        this.door = door;
        this.encoder = encoder;
        this.limiter = limiter;
    }

    public record Ask(UUID id, String password) { }

    @GetMapping
    public TakeoutService.Inside inside(Authentication auth) { return service.inside(auth); }

    /** The password again: a page left open on a desk is not enough. */
    @PostMapping
    public ResponseEntity<?> ask(@RequestBody Ask body, Authentication auth, HttpServletRequest request) {
        AppUser me = door.owner(auth);
        if (body.id() == null) throw new BadRequestException("ID_REQUIRED", "Demande incomplète.");
        String ip = request.getRemoteAddr();
        if (limiter.isBlocked(me.getEmail(), ip))
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).body(Map.of("code", "TOO_MANY_ATTEMPTS", "message", "Trop de tentatives. Réessayez dans 15 minutes."));
        if (body.password() == null || !encoder.matches(body.password(), me.getPasswordHash())) {
            limiter.recordFailure(me.getEmail(), ip);
            throw new BusinessRuleException("WRONG_PASSWORD", "Mot de passe incorrect.");
        }
        service.ask(me, body.id());
        return ResponseEntity.ok(Map.of("minutes", TakeoutService.MINUTES));
    }

    /** PA7: the browser saves it while the server makes it. */
    @GetMapping("/{id}/file")
    public void file(@PathVariable UUID id, Authentication auth, HttpServletResponse response) throws IOException {
        AppUser me = door.owner(auth);
        service.mine(me, id);
        service.write(me, id, () -> {
            response.setContentType("application/zip");
            response.setHeader("Content-Disposition", "attachment; filename=\"hydra-mes-donnees-" + LocalDate.now(ZoneId.of("Africa/Tunis")) + ".zip\"");
            response.setHeader("Cache-Control", "no-store");
        }, response.getOutputStream());
    }
}
