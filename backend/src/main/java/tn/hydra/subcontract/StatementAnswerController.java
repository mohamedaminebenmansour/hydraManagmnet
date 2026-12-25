package tn.hydra.subcontract;

import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * T169 (docs/modules/subcontract/releve.md): the answer of the subcontractor to his statement.
 *   GET  /api/subcontracts/{id}/answer              SUBCONTRACT_READ
 *   POST /api/subcontracts/{id}/answer/yes, /no     SUBCONTRACT_WRITE, typed for him
 *   POST /api/subcontracts/disputes/{id}/decide     SUBCONTRACT_VALIDATE
 */
@RestController
@RequestMapping("/api/subcontracts")
public class StatementAnswerController {

    private static final String WRITE = "hasAuthority('PERM_SUBCONTRACT_WRITE')";

    private final StatementAnswers answers;
    private final SubcontractAccess access;

    public StatementAnswerController(StatementAnswers answers, SubcontractAccess access) {
        this.answers = answers;
        this.access = access;
    }

    @GetMapping("/{id}/answer")
    @PreAuthorize("hasAuthority('PERM_SUBCONTRACT_READ')")
    public StatementAnswers.Page page(@PathVariable UUID id, Authentication auth) { return answers.page(access.me(auth), id); }

    @PostMapping(value = "/{id}/answer/yes", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(WRITE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void yes(@PathVariable UUID id, @RequestPart("yes") StatementAnswers.NewYes yes, @RequestPart(value = "paper", required = false) MultipartFile paper, Authentication auth) {
        answers.agree(auth, access.me(auth), id, yes, paper);
    }

    @PostMapping(value = "/{id}/answer/no", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @PreAuthorize(WRITE)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void no(@PathVariable UUID id, @RequestPart("no") StatementAnswers.NewDispute no, @RequestPart(value = "paper", required = false) MultipartFile paper, Authentication auth) {
        answers.contest(auth, access.me(auth), id, no, paper);
    }

    @PostMapping("/disputes/{id}/decide")
    @PreAuthorize("hasAuthority('PERM_SUBCONTRACT_VALIDATE')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void decide(@PathVariable UUID id, @RequestBody StatementAnswers.Decision body, Authentication auth) { answers.decide(access.me(auth), id, body); }
}
