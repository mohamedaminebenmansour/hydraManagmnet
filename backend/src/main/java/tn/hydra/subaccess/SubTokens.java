package tn.hydra.subaccess;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.auth.phone.PhoneCodes;
import tn.hydra.auth.second.SecretBox;
import tn.hydra.common.QrSquares;
import tn.hydra.tenant.TenantContext;

import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.OffsetDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** T381 (CS3, CS4): the code shown once by the office and the token of his phone. Only prints are kept. What opens a phone of the company opens nothing here, and the contrary. */
@Component
public class SubTokens {

    private static final int SECRET_BYTES = 32, CODE_BYTES = 16, DIGITS = 10, HALF = DIGITS / 2, MINUTES = 15, TRIES = 5;
    /** What the image holds: the app knows that it is not the code of a person of the company. */
    static final String IMAGE = "HYDRA-ST-";

    public record Shown(UUID person, String personName, String firm, String code, List<String> rows, OffsetDateTime until) {}

    record Found(UUID code, SubPerson person) {}

    private final JdbcTemplate jdbc;
    private final SecretBox box;

    public SubTokens(JdbcTemplate jdbc, SecretBox box) {
        this.jdbc = jdbc;
        this.box = box;
    }

    /** One code at a time for each person. */
    Shown code(UUID org, UUID person, String name, String firm, UUID by) {
        jdbc.update("update sub_code set used_at = now() where person_id = ? and org_id = ? and used_at is null", person, org);
        OffsetDateTime until = OffsetDateTime.now().plusMinutes(MINUTES);
        for (int i = 0; i < TRIES; i++) {
            String code = digits();
            if (jdbc.update("insert into sub_code (id, org_id, person_id, code_hash, made_by, expires_at) values (?, ?, ?, ?, ?, ?) on conflict (code_hash) do nothing",
                    UUID.randomUUID(), org, person, codePrint(code), by, until) == 0) continue;
            return new Shown(person, name, firm, code.substring(0, HALF) + " " + code.substring(HALF), QrSquares.of(IMAGE + code), until);
        }
        throw new IllegalStateException("No free code after " + TRIES + " tries");
    }

    /** Before the company is known. */
    Optional<Found> find(String typed) {
        String code = typed == null ? "" : typed.trim().toUpperCase().replace(IMAGE, "").replaceAll("\\s", "");
        if (!code.matches("\\d{" + DIGITS + "}")) return Optional.empty();
        return jdbc.query("select * from hydra_sub_code_lookup(?)", (rs, i) -> new Found(rs.getObject("id", UUID.class),
                new SubPerson(rs.getObject("person_id", UUID.class), rs.getObject("org_id", UUID.class), rs.getObject("party_id", UUID.class), null)), codePrint(code)).stream().findFirst();
    }

    /** True once, even when two phones send the same code together. */
    boolean use(UUID code) { return jdbc.update("update sub_code set used_at = now() where id = ? and used_at is null and expires_at > now()", code) == 1; }

    String create(SubPerson person, UUID phone, String name) {
        String secret = HexFormat.of().formatHex(box.random(SECRET_BYTES));
        jdbc.update("insert into sub_phone (id, org_id, person_id, name, token_hash) values (?, ?, ?, ?, ?)", phone, person.orgId(), person.id(), name, print(phone, secret));
        return phone + "." + secret;
    }

    /** Empty: closed, stopped, silent for too long, or a token of somebody else. Asked at each call, so that closing is true at once. */
    Optional<SubPerson> read(String token) {
        String[] parts = token == null ? new String[0] : token.split("\\.", 2);
        UUID phone = parts.length == 2 ? uuid(parts[0]) : null;
        if (phone == null) return Optional.empty();
        record Row(SubPerson person, String print, boolean longAgo) {}
        Row r = jdbc.query("select * from hydra_sub_phone_lookup(?)", (rs, i) -> new Row(new SubPerson(rs.getObject("person_id", UUID.class), rs.getObject("org_id", UUID.class),
                rs.getObject("party_id", UUID.class), phone), rs.getString("token_hash"), rs.getBoolean("seen_long_ago")), phone).stream().findFirst().orElse(null);
        if (r == null || !MessageDigest.isEqual(r.print().getBytes(StandardCharsets.UTF_8), print(phone, parts[1]).getBytes(StandardCharsets.UTF_8))) return Optional.empty();
        if (r.longAgo()) TenantContext.runAs(r.person().orgId(), null, () -> jdbc.update("update sub_phone set last_seen_at = now() where id = ?", phone));
        return Optional.of(r.person());
    }

    void stop(SubPerson person) { jdbc.update("update sub_phone set revoked_at = now() where id = ? and org_id = ? and revoked_at is null", person.phone(), person.orgId()); }

    /** TP13: it always begins with 9, and the code of a person of the company never does. The app has one box and knows at the first digit how many will come. */
    private String digits() {
        String all = new BigInteger(1, box.random(CODE_BYTES)).mod(BigInteger.TEN.pow(DIGITS - 1)).toString();
        return PhoneCodes.OUTSIDE + "0".repeat(DIGITS - 1 - all.length()) + all;
    }

    private String codePrint(String code) { return box.print("sub-code|" + code); }

    private String print(UUID phone, String secret) { return box.print("sub-phone|" + phone + "|" + secret); }

    private static UUID uuid(String text) {
        try {
            return UUID.fromString(text);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
