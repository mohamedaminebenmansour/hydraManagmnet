package tn.hydra.security;

import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

/** T201 (PA1, PS1): the two acts nobody can be given with a right: taking all the data away, and letting the support in. */
@Component
public class OwnerDoor {

    private final AppUserRepository users;

    public OwnerDoor(AppUserRepository users) { this.users = users; }

    public AppUser owner(Authentication auth) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        if (!Boolean.TRUE.equals(me.getIsOwner())) throw new AccessDeniedException("OWNER_ONLY");
        return me;
    }
}
