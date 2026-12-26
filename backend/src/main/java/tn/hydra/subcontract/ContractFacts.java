package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/** T177 (contrat-faits.md CF1 to CF6): what the signed papers say, as stored, and which answer counts on a day. Every module that needs a fact asks here. */
@Component
public class ContractFacts {

    /** money: it moves money, so it counts only when a second person has read it (CF4). choices empty: no choice. many: several choices at once. */
    public enum Kind {
        PRICE(false, Map.of("YES", "écrit dans le papier"), false),
        START(false, words("DAY", "un jour fixé", "ORDER", "à l'ordre de commencer"), false),
        DAYS(false, Map.of(), false),
        DAYS_OFF(false, words("WEATHER", "intempéries", "OUR_LATE", "notre retard"), true),
        LATE(true, words("DAY_AMOUNT", "un montant par jour", "DAY_RATE", "une part du contrat par jour", "LEVELS", "des paliers"), false),
        LATE_CAP(true, Map.of(), false),
        NOTICE(false, Map.of(), false),
        OUR_LATE(false, words("DAYS", "ses jours sont ajoutés", "WORKERS", "ses ouvriers arrêtés sont payés"), true),
        PAY(true, words("ATTACHMENT", "après l'attachement", "CLIENT", "après le paiement du client"), false),
        ACCEPTS(false, words("US", "nous", "CONTROL", "le bureau de contrôle", "CLIENT", "le client"), true),
        PAPERS(false, words("CNSS", "attestation CNSS", "WORKERS", "preuve que ses ouvriers sont payés", "INSURANCE", "assurance"), true),
        LOSSES(false, Map.of(), false),
        MEASURES(false, words("US", "nous", "HIM", "lui", "BOTH", "les deux ensemble"), false);

        final boolean money, many;
        final Map<String, String> choices;

        Kind(boolean money, Map<String, String> choices, boolean many) {
            this.money = money;
            this.choices = choices;
            this.many = many;
        }

        private static Map<String, String> words(String... pairs) {
            Map<String, String> out = new LinkedHashMap<>();
            for (int i = 0; i < pairs.length; i += 2) out.put(pairs[i], pairs[i + 1]);
            return out;
        }

        /** « nous, le client ». */
        String said(String choice) {
            return Arrays.stream(choice.split(",")).map(c -> choices.getOrDefault(c, c)).collect(Collectors.joining(", "));
        }
    }

    /** nothing: « rien n'est écrit ». from: the day of the avenant, null = since the contract. corrects: the answer that this one replaces. */
    public record Fact(UUID id, Kind kind, boolean nothing, LocalDate day, BigDecimal number, BigDecimal share, String choice, String levels, String page, String source, UUID corrects,
                       Integer amendment, LocalDate from, String reason, UUID typedById, String typedBy, OffsetDateTime typedAt, String readBy, OffsetDateTime readAt, boolean samePerson) {

        boolean waits() { return kind.money && readAt == null; }
        boolean chose(String c) { return choice != null && List.of(choice.split(",")).contains(c); }
        int days() { return number.intValueExact(); }
    }

    private final JdbcTemplate jdbc;

    ContractFacts(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final String SQL = """
            select f.contract_id, f.id, f.kind, f.answer, f.day, f.number, f.share, f.choice, f.levels, f.page, f.source, f.corrects_id, a.number, f.from_on, f.reason,
                   f.typed_by, coalesce(t.full_name, t.email), f.typed_at, coalesce(r.full_name, r.email), f.read_at, f.read_by = f.typed_by
              from sub_contract_fact f join app_user t on t.id = f.typed_by left join app_user r on r.id = f.read_by left join sub_amendment a on a.id = f.amendment_id
            """;

    /** Every answer of a contract, the replaced ones too, oldest first. */
    List<Fact> all(UUID orgId, UUID contractId) {
        return read(SQL + " where f.org_id = ? and f.contract_id = ? order by f.typed_at, f.id", orgId, contractId).getOrDefault(contractId, List.of());
    }

    /** CF3: the answers of the signed contracts that say when he is paid. */
    Map<UUID, List<Fact>> payDays(UUID orgId) {
        return read(SQL + " join sub_contract_check k on k.contract_id = f.contract_id and k.signed_at is not null where f.org_id = ? and f.kind = 'PAY' order by f.typed_at, f.id", orgId);
    }

    /** T178: the notice for the material, of these contracts. */
    Map<UUID, List<Fact>> notices(UUID orgId, UUID[] contracts) {
        return read(SQL + " where f.org_id = ? and f.kind = 'NOTICE' and f.contract_id = any (?) order by f.typed_at, f.id", orgId, contracts);
    }

    private Map<UUID, List<Fact>> read(String sql, Object... args) {
        Map<UUID, List<Fact>> out = new LinkedHashMap<>();
        jdbc.query(sql, rs -> {
            out.computeIfAbsent(rs.getObject(1, UUID.class), k -> new java.util.ArrayList<>()).add(new Fact(rs.getObject(2, UUID.class), Kind.valueOf(rs.getString(3)), "NOTHING".equals(rs.getString(4)),
                    SubcontractAccess.day(rs.getDate(5)), rs.getBigDecimal(6), rs.getBigDecimal(7), rs.getString(8), rs.getString(9), rs.getString(10), rs.getString(11), rs.getObject(12, UUID.class),
                    (Integer) rs.getObject(13), SubcontractAccess.day(rs.getDate(14)), rs.getString(15), rs.getObject(16, UUID.class), rs.getString(17), rs.getObject(18, OffsetDateTime.class),
                    rs.getString(19), rs.getObject(20, OffsetDateTime.class), rs.getBoolean(21)));
        }, args);
        return out;
    }

    /** What the paper says on this day, read by a second person or not: the answers that the page shows. */
    static Map<Kind, Fact> now(List<Fact> all, LocalDate day) {
        List<UUID> replaced = all.stream().map(Fact::corrects).filter(java.util.Objects::nonNull).toList();
        Map<Kind, Fact> out = new EnumMap<>(Kind.class);
        for (Fact f : all) {
            if (replaced.contains(f.id()) || f.from() != null && f.from().isAfter(day)) continue;
            Fact had = out.get(f.kind());
            if (had == null || had.from() == null || f.from() != null && !f.from().isBefore(had.from())) out.put(f.kind(), f);
        }
        return out;
    }

    /** CF4, CF6: what counts on this day. An answer that moves money and was not read yet leaves the place to the one before it. « Rien n'est écrit » counts for nothing. */
    static Map<Kind, Fact> counting(List<Fact> all, LocalDate day) {
        Map<Kind, Fact> out = now(all.stream().filter(f -> !f.waits()).toList(), day);
        out.values().removeIf(Fact::nothing);
        return out;
    }
}
