package tn.hydra.stock.catalogue;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

/** T136: who is asking. The controllers of the catalogue do not read the database themselves (BE-03). */
@Component
class CatalogueAccess {

    private final AppUserRepository users;

    CatalogueAccess(AppUserRepository users) { this.users = users; }

    AppUser me(Authentication auth) { return users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user")); }
}
