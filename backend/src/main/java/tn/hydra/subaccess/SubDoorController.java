package tn.hydra.subaccess;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.subcontract.HisAccount;
import tn.hydra.subcontract.StatementAnswers;

import java.util.List;
import java.util.UUID;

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
    private final HisAccount account;
    private final SubProposals proposals;
    private final StatementAnswers answers;

    public SubDoorController(SubSignIn signIn, SubTokens tokens, SubStart start, HisAccount account, SubProposals proposals, StatementAnswers answers) {
        this.answers = answers;
        this.signIn = signIn;
        this.tokens = tokens;
        this.start = start;
        this.account = account;
        this.proposals = proposals;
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

    public record Work(List<HisAccount.Contract> contracts) {}

    /** T383 « Mon travail, mon argent ». */
    @GetMapping("/work")
    @PreAuthorize(HIS)
    public Work work(Authentication auth) {
        SubPerson me = SubPerson.of(auth);
        return new Work(account.of(me.orgId(), me.partyId()));
    }

    /** T431 « Je ne suis pas d'accord »: one line of his account, with his reason. Twice the same id is once. */
    @PostMapping("/contracts/{id}/answer")
    @PreAuthorize(HIS)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void answer(@PathVariable UUID id, @RequestBody StatementAnswers.NewDispute no, Authentication auth) {
        SubPerson me = SubPerson.of(auth);
        answers.contestHimself(me.orgId(), me.partyId(), me.id(), id, no);
    }

    /** T384: what he proposes. Nothing counts before our foreman confirms. */
    @PostMapping("/entries")
    @PreAuthorize(HIS)
    public SubProposals.Results propose(@RequestBody SubProposals.Batch batch, Authentication auth) { return proposals.receive(SubPerson.of(auth), batch); }

    @GetMapping("/entries")
    @PreAuthorize(HIS)
    public SubProposals.Mine proposed(Authentication auth) { return proposals.mine(SubPerson.of(auth)); }
}
