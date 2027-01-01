package tn.hydra.subaccess;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tn.hydra.auth.LoginRateLimiter;
import tn.hydra.tenant.TenantContext;

import java.util.Map;
import java.util.UUID;

/** T381 (CS3): he enters with the code shown by the office, never with a password. Wrong codes are counted for one address, as those of the phones of the company. */
@Service
public class SubSignIn {

    private static final int NAME = 80;
    private static final String TRIES = "sub-code ";

    public record Request(String code, String phoneName) {}

    /** token: shown once. firm: his, company: the one that gave him the access. */
    public record Answer(String token, UUID phoneId, UUID personId, String personName, String firm, String company) {}

    private final SubTokens tokens;
    private final LoginRateLimiter tries;
    private final JdbcTemplate jdbc;

    public SubSignIn(SubTokens tokens, LoginRateLimiter tries, JdbcTemplate jdbc) {
        this.tokens = tokens;
        this.tries = tries;
        this.jdbc = jdbc;
    }

    ResponseEntity<?> signIn(Request r, String ip) {
        String together = TRIES + ip;
        if (tries.isBlocked(together, ip)) return refuse(HttpStatus.TOO_MANY_REQUESTS, "TOO_MANY_ATTEMPTS", "Trop de tentatives. Réessayez dans 15 minutes.");
        SubTokens.Found found = tokens.find(r.code()).orElse(null);
        if (found == null) {
            tries.recordFailure(together, ip);
            return refuse(HttpStatus.UNAUTHORIZED, "WRONG_PHONE_CODE", "Ce code n'est plus bon. Demandez un nouveau code au bureau.");
        }
        return TenantContext.callAs(found.person().orgId(), null, () -> {
            if (!tokens.use(found.code())) return refuse(HttpStatus.UNAUTHORIZED, "WRONG_PHONE_CODE", "Ce code n'est plus bon. Demandez un nouveau code au bureau.");
            UUID phone = UUID.randomUUID();
            String token = tokens.create(found.person(), phone, name(r.phoneName()));
            return jdbc.queryForObject("select s.name, t.name, o.name from sub_person s join party t on t.id = s.party_id join organization o on o.id = s.org_id where s.id = ?",
                    (rs, i) -> ResponseEntity.ok(new Answer(token, phone, found.person().id(), rs.getString(1), rs.getString(2), rs.getString(3))), found.person().id());
        });
    }

    private static String name(String typed) {
        String name = typed == null || typed.isBlank() ? "Téléphone" : typed.trim();
        return name.length() <= NAME ? name : name.substring(0, NAME);
    }

    private static ResponseEntity<?> refuse(HttpStatus status, String code, String message) { return ResponseEntity.status(status).body(Map.of("code", code, "message", message)); }
}
