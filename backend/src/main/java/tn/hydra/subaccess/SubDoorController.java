package tn.hydra.subaccess;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * T381 (CS6): every address that a subcontractor may call. All of them are here or beside, under {@code /api/sub/}, and none takes the number of a firm: it is the one of his token.
 * Everywhere else his token is nothing: SubEveryAddressTest calls each address of the server.
 */
@RestController
@RequestMapping("/api/sub")
public class SubDoorController {

    static final String HIS = "hasAuthority('" + SubPerson.AUTHORITY + "')";

    private final SubSignIn signIn;
    private final SubTokens tokens;
    private final SubStart start;

    public SubDoorController(SubSignIn signIn, SubTokens tokens, SubStart start) {
        this.signIn = signIn;
        this.tokens = tokens;
        this.start = start;
    }

    @PostMapping("/sign-in")
    public ResponseEntity<?> signIn(@RequestBody SubSignIn.Request body, HttpServletRequest request) { return signIn.signIn(body, request.getRemoteAddr()); }

    @PostMapping("/sign-out")
    @PreAuthorize(HIS)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void signOut(Authentication auth) { tokens.stop(SubPerson.of(auth)); }

    @GetMapping("/start")
    @PreAuthorize(HIS)
    public SubStart.Start start(Authentication auth) { return start.read(SubPerson.of(auth)); }
}
