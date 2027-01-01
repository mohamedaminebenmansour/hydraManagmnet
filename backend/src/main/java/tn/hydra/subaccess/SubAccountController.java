package tn.hydra.subaccess;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/** T381: the page « Accès des sous-traitants » of the office. Who gives an access manages the accounts and may already read the contracts. */
@RestController
@RequestMapping("/api/sub-accounts")
public class SubAccountController {

    private static final String MANAGE = "hasAuthority('PERM_USER_UPDATE') and hasAuthority('PERM_SUBCONTRACT_READ')";

    public record Door(Boolean open) {}

    public record Opening(UUID partyId, String name) {}

    private final SubAccounts accounts;

    public SubAccountController(SubAccounts accounts) { this.accounts = accounts; }

    @GetMapping
    @PreAuthorize(MANAGE)
    public SubAccounts.Page page(Authentication auth) { return accounts.page(auth); }

    @PutMapping("/door")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS') and " + MANAGE)
    public SubAccounts.Page door(@RequestBody Door body, Authentication auth) { return accounts.door(auth, body.open()); }

    @PostMapping
    @PreAuthorize(MANAGE)
    public SubTokens.Shown open(@RequestBody Opening body, Authentication auth) { return accounts.open(auth, body.partyId(), body.name()); }

    @PostMapping("/{id}/code")
    @PreAuthorize(MANAGE)
    public SubTokens.Shown code(@PathVariable UUID id, Authentication auth) { return accounts.again(auth, id); }

    @PostMapping("/{id}/close")
    @PreAuthorize(MANAGE)
    public SubAccounts.Page close(@PathVariable UUID id, Authentication auth) { return accounts.close(auth, id); }
}
