package tn.hydra.timeline;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** T83: « Historique » of any record that has a page. Spec: docs/modules/platform/historique.md. */
@RestController
@RequestMapping("/api/history")
public class HistoryController {

    private final RecordGate gate;
    private final ChangeHistoryService history;

    HistoryController(RecordGate gate, ChangeHistoryService history) {
        this.gate = gate;
        this.history = history;
    }

    @GetMapping("/{kind}")
    @PreAuthorize("@recordGate.mayOpen(authentication, #kind)")
    public ChangeHistoryService.History read(@PathVariable RecordKind kind, @RequestParam(required = false) UUID id,
                                             @RequestParam(defaultValue = "0") int page, Authentication auth) {
        return history.read(gate.open(auth, kind, id), kind, id == null ? null : id.toString(), page);
    }
}
