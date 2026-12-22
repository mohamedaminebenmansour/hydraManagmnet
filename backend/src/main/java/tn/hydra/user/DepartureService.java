package tn.hydra.user;

import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.count.HeldMoney;
import tn.hydra.common.BusinessRuleException;

import java.util.List;
import java.util.UUID;

/**
 * T37 A11 (docs/modules/cash/depart-detenteur.md, D179): a person leaves once the money he holds is handed over. The access can
 * always be cut at once: a lock that waits for a cash count would leave a dismissed person inside.
 */
@Service
public class DepartureService {

    private final UserService users;
    private final AppUserRepository accounts;
    private final HeldMoney held;
    private final EventLogService audit;

    public DepartureService(UserService users, AppUserRepository accounts, HeldMoney held, EventLogService audit) {
        this.users = users;
        this.accounts = accounts;
        this.held = held;
        this.audit = audit;
    }

    @Transactional(readOnly = true)
    public List<HeldMoney.Item> held(Authentication auth, UUID person) {
        return held.of(accounts.findByEmail(auth.getName()).orElseThrow(), person);
    }

    /** cutNow: the caller has read what is left and closes the access before the handover. */
    @Transactional
    public void deactivate(Authentication auth, UUID person, boolean cutNow) {
        List<HeldMoney.Item> left = held(auth, person);
        if (!left.isEmpty() && !cutNow) {
            throw new BusinessRuleException("STILL_HOLDS", "Cette personne a encore de l'argent de la société. " + left.get(0).text());
        }
        users.deactivateUser(auth, person);
        if (!left.isEmpty()) audit.log("USER_LEFT_WITH_MONEY", "app_user", person, "{\"items\":" + left.size() + "}");
    }
}
