package tn.hydra.cost;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.hydra.user.AppUser;

import java.util.UUID;

/**
 * V1.7 (D147) « Coûts par lot ».
 *   GET /api/costs/summary(/export)?projectId&nature      one row per lot: marché, engagé, réalisé, payé (COST_READ)
 *   GET /api/costs/parts(/export)?(filters)&page&size     the expenses behind the figures (COST_READ)
 *   GET /api/costs/options/{projectId}                    lots and articles for the pickers
 *   GET /api/costs/key/{kind}/{id}                        key of a document; kind = BC, FACTURE or MOVEMENT
 *   PUT /api/costs/key/{kind}/{id}                        COST_ASSIGN; an empty list removes the key
 */
@RestController
@RequestMapping("/api/costs")
public class CostController {

    private final CostQuery query;
    private final CostKeyService keys;

    public CostController(CostQuery query, CostKeyService keys) {
        this.query = query;
        this.keys = keys;
    }

    @GetMapping("/summary")
    @PreAuthorize("hasAuthority('PERM_COST_READ')")
    public CostQuery.Summary summary(@RequestParam UUID projectId, @RequestParam(required = false) String nature, Authentication auth) {
        return query.summary(visible(auth, projectId), projectId, nature);
    }

    @GetMapping("/summary/export")
    @PreAuthorize("hasAuthority('PERM_COST_READ')")
    public ResponseEntity<byte[]> exportSummary(@RequestParam UUID projectId, @RequestParam(required = false) String nature,
                                                Authentication auth) {
        return excel(query.exportSummary(visible(auth, projectId), projectId, nature), "couts-par-lot.xlsx");
    }

    @GetMapping("/parts")
    @PreAuthorize("hasAuthority('PERM_COST_READ')")
    public CostQuery.PartPage parts(
            @RequestParam(required = false) UUID projectId, @RequestParam(required = false) String place,
            @RequestParam(required = false) String lot, @RequestParam(required = false) String nature,
            @RequestParam(required = false) String kind, @RequestParam(required = false) String q,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return query.parts(keys.me(auth), new CostQuery.Filter(projectId, place, lot, nature, kind, q), page, size);
    }

    @GetMapping("/parts/export")
    @PreAuthorize("hasAuthority('PERM_COST_READ')")
    public ResponseEntity<byte[]> exportParts(
            @RequestParam(required = false) UUID projectId, @RequestParam(required = false) String place,
            @RequestParam(required = false) String lot, @RequestParam(required = false) String nature,
            @RequestParam(required = false) String kind, @RequestParam(required = false) String q, Authentication auth) {
        return excel(query.exportParts(keys.me(auth), new CostQuery.Filter(projectId, place, lot, nature, kind, q)), "depenses.xlsx");
    }

    @GetMapping("/options/{projectId}")
    @PreAuthorize("hasAnyAuthority('PERM_COST_READ', 'PERM_COST_ASSIGN')")
    public CostKeyService.Options options(@PathVariable UUID projectId, Authentication auth) {
        return keys.options(auth, projectId);
    }

    @GetMapping("/key/{kind}/{id}")
    @PreAuthorize("hasAnyAuthority('PERM_COST_READ', 'PERM_COST_ASSIGN')")
    public CostKeyService.KeyState key(@PathVariable String kind, @PathVariable UUID id, Authentication auth) {
        return keys.get(auth, kind, id);
    }

    @PutMapping("/key/{kind}/{id}")
    @PreAuthorize("hasAuthority('PERM_COST_ASSIGN')")
    public CostKeyService.KeyState save(@PathVariable String kind, @PathVariable UUID id,
                                        @RequestBody CostKeyService.SaveRequest req, Authentication auth) {
        return keys.save(auth, kind, id, req);
    }

    private AppUser visible(Authentication auth, UUID projectId) {
        AppUser me = keys.me(auth);
        keys.requireProject(me, projectId);
        return me;
    }

    private static ResponseEntity<byte[]> excel(byte[] file, String name) {
        return ResponseEntity.ok()
                .header("Content-Disposition", "attachment; filename=\"" + name + "\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(file);
    }
}
