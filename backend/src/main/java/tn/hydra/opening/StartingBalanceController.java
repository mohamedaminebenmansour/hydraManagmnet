package tn.hydra.opening;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.util.UUID;

/**
 * T118 (docs/modules/platform/soldes-de-depart.md): the balances copied from before HYDRA.
 *   GET  /api/starting-balances, /export          each kind with the right to read it
 *   POST /api/starting-balances/{kind}/{ref}/check   it was compared with a paper; the right that validates this kind, and not the person who typed it
 *   POST /api/starting-balances/{kind}/{ref}/undo    it is « non vérifié » again, with a reason
 */
@RestController
@RequestMapping("/api/starting-balances")
@PreAuthorize("hasAnyAuthority('PERM_CASH_READ', 'PERM_BANK_READ', 'PERM_SUBCONTRACT_READ', 'PERM_MARKET_READ')")
public class StartingBalanceController {

    private final StartingBalanceQuery query;
    private final StartingCheckService service;
    private final AppUserRepository users;

    public StartingBalanceController(StartingBalanceQuery query, StartingCheckService service, AppUserRepository users) {
        this.query = query;
        this.service = service;
        this.users = users;
    }

    @GetMapping
    public StartingBalanceQuery.Page list(@RequestParam(required = false) String kind, @RequestParam(required = false) String state, @RequestParam(required = false) UUID target,
                                          @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return query.list(me(auth), kind, state, target, q, page, size);
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> export(@RequestParam(required = false) String kind, @RequestParam(required = false) String state, @RequestParam(required = false) String q, Authentication auth) {
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"soldes-de-depart.xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")).body(query.export(me(auth), kind, state, q));
    }

    @PostMapping("/{kind}/{ref}/check")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void check(@PathVariable String kind, @PathVariable UUID ref, @RequestBody StartingCheckService.CheckRequest body, Authentication auth) { service.check(me(auth), kind, ref, body); }

    @PostMapping("/{kind}/{ref}/undo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void undo(@PathVariable String kind, @PathVariable UUID ref, @RequestBody StartingCheckService.UndoRequest body, Authentication auth) { service.undo(me(auth), kind, ref, body); }

    private AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(); }
}
