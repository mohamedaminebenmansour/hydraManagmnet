package tn.hydra.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class ToxicPairService {

    /** What makes the danger of each role of a pair. A role of the company that holds this right does the same work, whatever its name. */
    private static final Map<String, String> DUTY = Map.of("FINANCE", "CASH_POST", "ACHAT", "PURCHASE_WRITE", "QA", "QUALITY_WRITE", "CHEF_PROJET", "SUBCONTRACT_VALIDATE");

    private final JdbcTemplate jdbc;

    public ToxicPairService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public record RolePairConflict(String roleA, String roleB, String reason) {}

    /** Returns the refusal sentence if this set of role codes contains a forbidden combination. */
    public Optional<String> findConflict(Set<String> roleCodes) {
        List<RolePairConflict> conflicts = conflictingPairs(roleCodes);
        return conflicts.isEmpty() ? Optional.empty() : Optional.of(conflicts.get(0).reason());
    }

    /** Every forbidden ordered pair found in the set, so callers can record each override. */
    public List<RolePairConflict> conflictingPairs(Set<String> roleCodes) {
        Map<String, Set<String>> work = new LinkedHashMap<>();
        roleCodes.forEach(c -> work.put(c, Set.of(c)));
        return conflicts(work);
    }

    /** The same with the roles made by the company, read by what they allow. roles: code and id. */
    public List<RolePairConflict> conflictingPairs(Map<String, UUID> roles) {
        Map<String, Set<String>> work = new LinkedHashMap<>();
        roles.forEach((code, id) -> {
            Set<String> does = new HashSet<>(Set.of(code));
            List<String> rights = jdbc.queryForList("select rp.permission_id from role r join role_permission rp on rp.role_id = r.id where r.id = ? and r.org_id is not null", String.class, id);
            DUTY.forEach((role, right) -> { if (rights.contains(right)) does.add(role); });
            work.put(code, does);
        });
        return conflicts(work);
    }

    /** work: what each role held counts as. */
    private List<RolePairConflict> conflicts(Map<String, Set<String>> work) {
        List<RolePairConflict> found = new ArrayList<>();
        for (String a : work.keySet()) {
            for (String b : work.keySet()) {
                if (!a.equals(b)) reason(work.get(a), work.get(b)).ifPresent(r -> found.add(new RolePairConflict(a, b, r)));
            }
        }
        return found;
    }

    private Optional<String> reason(Set<String> one, Set<String> other) {
        for (String a : one) {
            for (String b : other) {
                List<String> reasons = jdbc.queryForList("select reason from incompatible_role_pair where role_a = ? and role_b = ?", String.class, a, b);
                if (!reasons.isEmpty()) return Optional.of(reasons.get(0));
            }
        }
        return Optional.empty();
    }
}
