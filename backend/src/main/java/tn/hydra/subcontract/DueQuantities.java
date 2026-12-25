package tn.hydra.subcontract;

import org.springframework.stereotype.Component;
import tn.hydra.subcontract.SubcontractAccess.Header;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T158 (docs/modules/project/quantites.md): what each contract of a chantier owes for, line by line. The same lines as the page of the contract. */
@Component
public class DueQuantities {

    /** seen: the quantity of his accepted on site, starting position included, by contract line; a line that cannot be told apart is absent (QT3). write: may prepare an attachement. */
    public record Due(Header head, List<AccountQuery.Line> lines, Map<UUID, BigDecimal> seen, boolean write) {}

    private final SubcontractAccess access;
    private final AccountQuery accounts;
    private final SiteWorkQuery site;

    public DueQuantities(SubcontractAccess access, AccountQuery accounts, SiteWorkQuery site) {
        this.access = access;
        this.accounts = accounts;
        this.site = site;
    }

    public List<Due> of(AppUser me, UUID projectId) {
        LocalDate today = LocalDate.now(SubcontractAccess.TUNIS);
        boolean write = access.may(me, projectId, SubcontractAccess.WRITE);
        return access.headers(me, SubcontractAccess.READ).stream().filter(h -> h.projectId().equals(projectId)).map(h -> {
            List<AccountQuery.Line> lines = accounts.lines(me, h.id());
            Map<UUID, BigDecimal> seen = new HashMap<>();
            site.of(me, h, lines, today).forEach((line, s) -> { if (s.done() != null) seen.put(line, s.done()); });
            return new Due(h, lines, seen, write);
        }).toList();
    }
}
