package tn.hydra.subcontract;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * T165 (docs/modules/subcontract/qui-apporte-quoi.md QA-1 to QA-5): reads who brings what. The nearest table counts, whole: contract, else chantier, else company; a signed contract
 * reads only its own. No table at all: null, and the one rule of the contract applies as before (ST7).
 */
@Component
public class SupplyTerms {

    public enum Kind {
        MATERIAL("Matériel"), MACHINE("Engin"), DRIVER("Chauffeur"), FUEL("Carburant"), LODGING("Logement"), OTHER("Autre");

        final String label;

        Kind(String label) { this.label = label; }
    }

    public enum Who { HE, FREE, DEDUCT, ASK }

    /** itemId: this article is said apart from the other material. */
    public record Term(Kind kind, UUID itemId, String itemName, Who who, BigDecimal price, String unit) {}

    /** from: CONTRACT, SITE or COMPANY. */
    public record Table(String from, List<Term> terms) {}

    /** decision: what the link to his account will write. price: of the contract, null when it gives none. text: said to a person, never with an amount. */
    public record Proposal(Who who, String decision, BigDecimal price, String text) {}

    private static final Pattern FUEL = Pattern.compile("^(gas-?oil|gazole|diesel|mazout|essence|carburant|fuel)\\b.*");
    /** Our driver, by the name of the trade; the other people lent are « Autre ». */
    private static final Pattern DRIVER = Pattern.compile("^(chauffeur|conducteur|operateur|grutier)\\b.*");

    private final JdbcTemplate jdbc;

    public SupplyTerms(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    /** The table that counts for this contract, or null. */
    public Table of(UUID org, UUID contractId, UUID projectId) {
        Boolean signed = jdbc.queryForObject("select exists (select 1 from sub_contract_check where org_id = ? and contract_id = ? and signed_at is not null)", Boolean.class, org, contractId);
        List<Term> own = rows(org, null, contractId);
        if (!own.isEmpty()) return new Table("CONTRACT", own);
        return Boolean.TRUE.equals(signed) ? null : of(org, projectId);
    }

    /** The table a new contract of this chantier starts from, or null. projectId null: the company's. */
    Table of(UUID org, UUID projectId) {
        List<Term> site = projectId == null ? List.of() : rows(org, projectId, null);
        if (!site.isEmpty()) return new Table("SITE", site);
        List<Term> company = rows(org, null, null);
        return company.isEmpty() ? null : new Table("COMPANY", company);
    }

    List<Term> rows(UUID org, UUID projectId, UUID contractId) {
        return jdbc.query("""
                select t.kind, t.item_id, i.name, t.who, t.price, t.unit from sub_supply_term t left join stock_item i on i.id = t.item_id
                 where t.org_id = ? and t.project_id is not distinct from ? and t.contract_id is not distinct from ?
                 order by array_position(array['MATERIAL', 'MACHINE', 'DRIVER', 'FUEL', 'LODGING', 'OTHER'], t.kind), t.item_id is not null, i.name
                """, (rs, n) -> new Term(Kind.valueOf(rs.getString(1)), rs.getObject(2, UUID.class), rs.getString(3), Who.valueOf(rs.getString(4)), rs.getBigDecimal(5), rs.getString(6)),
                org, projectId, contractId);
    }

    /** What the contract of this subcontractor on this chantier says of an article (itemId) or of a kind; null without a table or without one contract. */
    public Proposal said(UUID org, UUID projectId, UUID partyId, UUID itemId, Kind kind) {
        List<UUID> contract = jdbc.queryForList("select id from sub_contract where org_id = ? and project_id = ? and party_id = ? and archived_at is null", UUID.class, org, projectId, partyId);
        Table t = contract.size() != 1 ? null : of(org, contract.getFirst(), projectId);
        if (t == null) return null;
        if (itemId == null) return kind == null ? null : propose(t, kind, null, null);
        return jdbc.query("select name, uom from stock_item where id = ? and org_id = ?", (rs, n) -> item(t, itemId, rs.getString(1), rs.getString(2)), itemId, org).stream().findFirst().orElse(null);
    }

    /** The row of the article itself, else the one of its kind. An article is fuel by its name (written rule, FUEL). */
    static Proposal item(Table t, UUID itemId, String name, String unit) {
        return propose(t, fuel(name) ? Kind.FUEL : Kind.MATERIAL, itemId, unit);
    }

    static boolean fuel(String name) { return FUEL.matcher(AccountQuery.plain(name).trim()).matches(); }

    /** What the contract says of what the sheet of the day calls lent: hours of a machine, of a driver, of other people, or litres (QA-8). */
    static Proposal lent(Table t, String kind, String name, String unit) {
        Kind k = "L".equals(unit) ? Kind.FUEL : "MACHINE".equals(kind) ? Kind.MACHINE : DRIVER.matcher(AccountQuery.plain(name).trim()).matches() ? Kind.DRIVER : Kind.OTHER;
        return propose(t, k, null, unit);
    }

    /** « heure » of the contract and « h » of the sheet are one unit. */
    private static String unit(String u) {
        String s = u.trim().toLowerCase(java.util.Locale.ROOT);
        return switch (s) {
            case "heure", "heures", "hr" -> "h";
            case "litre", "litres", "lt" -> "l";
            default -> s;
        };
    }

    private static Proposal propose(Table t, Kind kind, UUID itemId, String unit) {
        Term own = t.terms().stream().filter(x -> x.itemId() != null && x.itemId().equals(itemId)).findFirst().orElse(null);
        Term term = own != null ? own : t.terms().stream().filter(x -> x.itemId() == null && x.kind() == kind).findFirst().orElse(null);
        String what = own != null ? own.itemName() : kind.label;
        if (term == null || term.who() == Who.ASK) return new Proposal(Who.ASK, "ASK", null, what + " : son contrat ne dit pas qui l'apporte, à décider.");
        return switch (term.who()) {
            case FREE -> new Proposal(Who.FREE, "OFFERED", null, what + " : son contrat dit que nous le donnons, sans déduction.");
            case DEDUCT -> {
                // A price per litre says nothing of a drum: another unit, and a person writes the price.
                boolean fits = term.price() != null && (unit == null || unit(term.unit()).equals(unit(unit)));
                yield new Proposal(Who.DEDUCT, "DEDUCT", fits ? term.price() : null, what + " : son contrat dit que nous le donnons et le déduisons.");
            }
            // Given although he had to bring it: no price was agreed, so nobody may guess that it is deducted.
            default -> new Proposal(Who.HE, "ASK", null, what + " : son contrat dit que c'est à lui de l'apporter.");
        };
    }
}
