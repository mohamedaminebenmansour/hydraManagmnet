package tn.hydra.process;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** T60 (D196) « Qui bloque quoi »: read-only, and for the gérant only ({@link BlockersQuery} checks the person). */
@RestController
public class BlockersController {

    private final BlockersQuery blockers;

    public BlockersController(BlockersQuery blockers) {
        this.blockers = blockers;
    }

    /** One line per person who must act. */
    @PreAuthorize("hasAuthority('PERM_PROCESS_ADMIN')")
    @GetMapping("/api/blockers")
    public BlockersQuery.GroupPage groups(Authentication auth, @RequestParam(required = false) UUID projectId, @RequestParam(required = false) String type,
                                          @RequestParam(required = false) String state, @RequestParam(required = false) String q,
                                          @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return blockers.groups(auth, new BlockersQuery.Filter(projectId, type, state, q), page, size);
    }

    /** who: the key of a line of the list above, or NOBODY. */
    @PreAuthorize("hasAuthority('PERM_PROCESS_ADMIN')")
    @GetMapping("/api/blockers/items")
    public BlockersQuery.ItemPage items(Authentication auth, @RequestParam String who, @RequestParam(required = false) UUID projectId,
                                        @RequestParam(required = false) String type, @RequestParam(required = false) String state,
                                        @RequestParam(required = false) String q,
                                        @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return blockers.items(auth, who, new BlockersQuery.Filter(projectId, type, state, q), page, size);
    }

    /** « Exporter Excel »: the people, then every item; with who, for this line only. */
    @PreAuthorize("hasAuthority('PERM_PROCESS_ADMIN')")
    @GetMapping("/api/blockers/export")
    public ResponseEntity<byte[]> export(Authentication auth, @RequestParam(required = false) String who,
                                         @RequestParam(required = false) UUID projectId, @RequestParam(required = false) String type,
                                         @RequestParam(required = false) String state, @RequestParam(required = false) String q) {
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"qui-bloque-quoi.xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(blockers.export(auth, who, new BlockersQuery.Filter(projectId, type, state, q)));
    }
}
