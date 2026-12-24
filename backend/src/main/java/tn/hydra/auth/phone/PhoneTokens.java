package tn.hydra.auth.phone;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;
import tn.hydra.auth.second.SecretBox;
import tn.hydra.security.HydraUserDetailsService;
import tn.hydra.tenant.TenantContext;
import tn.hydra.user.AppUser;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

/**
 * T128 (TP2, TP3): the token of a phone, « number of the phone . secret ». Only its print is kept, and the print holds the
 * password too: a new password stops the phone. The rights are read at each call, never written in the token.
 */
@Component
public class PhoneTokens {

    private static final int SECRET_BYTES = 32;

    private record Row(UUID userId, UUID orgId, String email, String passwordHash, String tokenHash, boolean seenLongAgo) {}

    private final JdbcTemplate jdbc;
    private final SecretBox box;
    private final HydraUserDetailsService accounts;

    public PhoneTokens(JdbcTemplate jdbc, SecretBox box, HydraUserDetailsService accounts) {
        this.jdbc = jdbc;
        this.box = box;
        this.accounts = accounts;
    }

    /** Called inside the company of the person. The answer is shown once, to the phone. */
    String create(AppUser user, UUID phone, String name) {
        String secret = HexFormat.of().formatHex(box.random(SECRET_BYTES));
        jdbc.update("insert into mobile_phone (id, org_id, user_id, name, token_hash) values (?, ?, ?, ?, ?)",
                phone, user.getOrgId(), user.getId(), name, print(phone, secret, user.getPasswordHash()));
        return phone + "." + secret;
    }

    /** The person of this phone with the rights of today. Empty: stopped, silent for too long, or not a token of ours. */
    Optional<Authentication> read(String token) {
        String[] parts = token == null ? new String[0] : token.split("\\.", 2);
        UUID phone = parts.length == 2 ? uuid(parts[0]) : null;
        if (phone == null) return Optional.empty();
        Row r = jdbc.query("select * from hydra_phone_lookup(?)", (rs, i) -> new Row(rs.getObject("user_id", UUID.class),
                rs.getObject("org_id", UUID.class), rs.getString("email"), rs.getString("password_hash"), rs.getString("token_hash"),
                rs.getBoolean("seen_long_ago")), phone).stream().findFirst().orElse(null);
        if (r == null || !same(r.tokenHash(), print(phone, parts[1], r.passwordHash()))) return Optional.empty();
        if (r.seenLongAgo()) {
            TenantContext.runAs(r.orgId(), r.userId(), () -> jdbc.update("update mobile_phone set last_seen_at = now() where id = ?", phone));
        }
        UserDetails account = accounts.loadUserByUsername(r.email());
        UsernamePasswordAuthenticationToken auth = UsernamePasswordAuthenticationToken.authenticated(account, null, account.getAuthorities());
        auth.setDetails(phone);
        return Optional.of(auth);
    }

    /** The phone that makes this call. */
    public static UUID phoneOf(Authentication auth) {
        if (auth.getDetails() instanceof UUID phone) return phone;
        throw new IllegalStateException("Not a call of a phone");
    }

    private String print(UUID phone, String secret, String passwordHash) { return box.print(phone + "|" + secret + "|" + passwordHash); }

    private static boolean same(String a, String b) {
        return MessageDigest.isEqual(a.getBytes(StandardCharsets.UTF_8), b.getBytes(StandardCharsets.UTF_8));
    }

    private static UUID uuid(String text) {
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
