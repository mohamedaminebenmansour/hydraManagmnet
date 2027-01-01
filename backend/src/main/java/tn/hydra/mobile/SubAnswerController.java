package tn.hydra.mobile;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** T384: what the subcontractors propose, on the page of the day of the office. The phone of the foreman reads it in its start page and answers with an entry PROPOSAL. */
@RestController
@RequestMapping("/api/sub-proposals")
public class SubAnswerController {

    /** answerId: made by the page, so that two presses count once. */
    public record Said(UUID answerId, Boolean accepted, String reason) {}

    private final SubAnswers answers;

    public SubAnswerController(SubAnswers answers) { this.answers = answers; }

    @GetMapping
    @PreAuthorize("hasAnyAuthority('PERM_FIELD_CREATE', 'PERM_TICKET_WRITE')")
    public List<SubAnswers.Waiting> waiting(@RequestParam(required = false) UUID projectId, Authentication auth) { return answers.waiting(auth, projectId); }

    @PostMapping("/{id}/answer")
    @PreAuthorize("hasAnyAuthority('PERM_FIELD_CREATE', 'PERM_TICKET_WRITE')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void answer(@PathVariable UUID id, @RequestBody Said said, Authentication auth) {
        answers.answer(auth, said.answerId() == null ? UUID.randomUUID() : said.answerId(), new SubAnswers.Answer(id, said.accepted(), said.reason()), SubAnswers.fromOffice());
    }
}
