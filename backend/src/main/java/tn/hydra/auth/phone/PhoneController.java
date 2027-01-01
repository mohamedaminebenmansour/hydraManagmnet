package tn.hydra.auth.phone;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * T128 (docs/modules/user/connexion-telephone.md).
 *   POST /api/mobile/sign-in     the phone: password (and code) or the code of the office, answers the token once
 *   POST /api/me/phone-code, POST /api/phones/codes     T142: the code to show, for me or for somebody
 *   POST /api/mobile/sign-out    the phone: this phone stops
 *   PUT  /api/mobile/state       the phone: how it is (T408)
 *   GET  /api/phones, POST /api/phones/{id}/stop     the office: who manages the accounts
 *   PUT  /api/phones/setting     the office: how long a phone stays signed in
 *   PUT  /api/phones/silence     the office: after how many working days without news it is told (T146)
 */
@RestController
public class PhoneController {

    private final PhoneSignIn signIn;
    private final PhoneService phones;
    private final PhoneCodes codes;
    private final PhoneSilence silence;
    private final PhoneStates states;

    /** person: whose phone it is. */
    public record CodeFor(@NotNull UUID person) {}

    /** days: null = never. */
    public record SilenceRule(Integer days) {}

    public PhoneController(PhoneSignIn signIn, PhoneService phones, PhoneCodes codes, PhoneSilence silence, PhoneStates states) {
        this.states = states;
        this.silence = silence;
        this.signIn = signIn;
        this.codes = codes;
        this.phones = phones;
    }

    @PostMapping("/api/mobile/sign-in")
    public ResponseEntity<?> signIn(@RequestBody PhoneSignIn.Request body, HttpServletRequest request) {
        return signIn.signIn(body, request.getRemoteAddr());
    }

    @PostMapping("/api/mobile/sign-out")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void signOut(Authentication auth) { phones.stop(auth, PhoneTokens.phoneOf(auth)); }

    @PutMapping("/api/mobile/state")
    @PreAuthorize("isAuthenticated()")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void state(@RequestBody PhoneStates.Sent body, Authentication auth) { states.keep(auth, body); }

    @GetMapping("/api/phones")
    @PreAuthorize("hasAuthority('PERM_USER_UPDATE')")
    public PhoneService.Phones list(Authentication auth) { return phones.list(auth); }

    @PostMapping("/api/me/phone-code")
    @PreAuthorize("isAuthenticated()")
    public PhoneCodes.Shown myCode(Authentication auth) { return codes.forMe(auth); }

    @PostMapping("/api/phones/codes")
    @PreAuthorize("hasAuthority('PERM_USER_UPDATE')")
    public PhoneCodes.Shown code(@Valid @RequestBody CodeFor body, Authentication auth) { return codes.forPerson(auth, body.person()); }

    @PostMapping("/api/phones/{id}/stop")
    @PreAuthorize("hasAuthority('PERM_USER_UPDATE')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void stop(@PathVariable UUID id, Authentication auth) { phones.stop(auth, id); }

    @PutMapping("/api/phones/setting")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    public PhoneService.Phones change(@RequestBody PhoneService.Setting body, Authentication auth) { return phones.change(auth, body); }

    @PutMapping("/api/phones/silence")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    public PhoneService.Phones silence(@RequestBody SilenceRule body, Authentication auth) {
        silence.change(auth, body.days());
        return phones.list(auth);
    }
}
