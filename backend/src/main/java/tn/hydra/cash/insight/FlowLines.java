package tn.hydra.cash.insight;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.ExcelTable;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/** « Comme Excel » (T28): the lines behind a node of the tree, or behind the filter. Same view, same filter, same total (MT2). */
@Service
public class FlowLines {

    /** shared: this line is a part of a bigger payment. todo: PROOF, NATURE, PARTY, PROJECT. source, reason: T57, see PaymentSources. */
    public record Line(UUID movementId, String number, LocalDate date, String branch, String label, String partyName, String projectName, String nature,
                       String fromName, String toName, BigDecimal amount, boolean shared, String proof, List<String> todo, String source, String reason) {}

    public record Page(List<Line> items, long total, BigDecimal in, BigDecimal out, BigDecimal transfers, int page, int size) {}

    private static final String SELECT = """
            select f.movement_id, f.number, f.movement_date, f.branch, f.label, t.name as party, p.name as project,
                   case when f.grp = 'BACK' then f.money_kind else f.nature end as nature, a.name as from_name, b.name as to_name, f.amount,
                   abs(f.amount) <> (select m.amount from cash_movement m where m.id = f.movement_id) as shared, f.proof, f.todo, f.source, f.source_reason
            """;
    /** The last keys only make the order certain: a line never jumps from one page to the next. */
    private static final String ORDER = " order by f.movement_date desc, f.number desc nulls last, f.movement_id, f.amount desc, p.name nulls last, f.nature nulls last";
    private static final int EXPORT_LIMIT = 50_000;

    private final JdbcTemplate jdbc;
    private final FlowQuery flows;

    public FlowLines(JdbcTemplate jdbc, FlowQuery flows) {
        this.jdbc = jdbc;
        this.flows = flows;
    }

    @Transactional(readOnly = true)
    public Page page(Authentication auth, FlowFilter f, String view, String path, int asked, int askedSize) {
        int page = Math.max(0, asked);
        int size = askedSize <= 0 || askedSize > 200 ? 50 : askedSize;
        FlowFilter.Where w = where(auth, f, view, path);
        // T211: which payments are on this page, with the cheap columns; the proof and the source of each are then read for these alone, not for the 20,000 of the company.
        record Found(UUID payment, int place) {}
        List<Found> found = jdbc.query("select f.movement_id, row_number() over (partition by f.movement_id order by f.amount desc, p.name nulls last, f.nature nulls last) as place" + w.from()
                + ORDER + " limit ? offset ?", (rs, i) -> new Found(rs.getObject(1, UUID.class), rs.getInt(2)), w.with(size, (long) page * size));
        List<Line> items = List.of();
        if (!found.isEmpty()) {
            FlowFilter.Where these = w.of(found.stream().map(Found::payment).distinct().toList());
            // The first payment may have parts at the end of the page before.
            items = jdbc.query(SELECT + these.from() + ORDER + " limit ? offset ?", (rs, i) -> line(rs), these.with(found.size(), found.getFirst().place() - 1));
        }
        List<Line> shown = items;
        return jdbc.queryForObject("""
                select count(*), coalesce(sum(f.amount) filter (where f.branch = 'IN'), 0), coalesce(sum(f.amount) filter (where f.branch = 'OUT'), 0),
                       coalesce(sum(f.amount) filter (where f.branch = 'TRANSFER'), 0)
                """ + w.from(), (rs, i) -> new Page(shown, rs.getLong(1), rs.getBigDecimal(2), rs.getBigDecimal(3), rs.getBigDecimal(4), page, size),
                w.args.toArray());
    }

    @Transactional(readOnly = true)
    public byte[] export(Authentication auth, FlowFilter f, String view, String path) {
        FlowFilter.Where w = where(auth, f, view, path);
        List<Object[]> rows = jdbc.query(SELECT + w.from() + ORDER + " limit ?", (rs, i) -> line(rs), w.with(EXPORT_LIMIT)).stream()
                .map(x -> new Object[] {x.date(), x.number(), branchName(x.branch()), x.label(), x.partyName(), x.projectName(), x.nature(), x.fromName(), x.toName(),
                        "IN".equals(x.branch()) ? x.amount() : null, "OUT".equals(x.branch()) ? x.amount() : null,
                        "TRANSFER".equals(x.branch()) ? x.amount() : null, proofName(x.proof()),
                        x.todo().stream().map(FlowLines::todoName).collect(Collectors.joining(", ")), sourceName(x.source()), x.reason()}).toList();
        return ExcelTable.write("Où va l'argent", new String[] {"Date", "N°", "Sens", "Libellé", "Tiers", "Chantier", "Nature", "Du compte", "Vers le compte",
                "Entrée", "Sortie", "Transfert", "Preuve", "À vérifier", "Source", "Raison sans document"}, rows);
    }

    private FlowFilter.Where where(Authentication auth, FlowFilter f, String view, String path) {
        FlowFilter.Where w = f.where(flows.me(auth));
        if (path != null && !path.isBlank()) FlowTree.narrow(w, FlowTree.place(FlowTree.view(view), path));
        return w;
    }

    private static Line line(ResultSet rs) throws SQLException {
        return new Line(rs.getObject("movement_id", UUID.class), rs.getString("number"), rs.getDate("movement_date").toLocalDate(), rs.getString("branch"),
                rs.getString("label"), rs.getString("party"), rs.getString("project"), FlowTree.nature(rs.getString("nature")), rs.getString("from_name"),
                rs.getString("to_name"), rs.getBigDecimal("amount"), rs.getBoolean("shared"), rs.getString("proof"),
                List.of((String[]) rs.getArray("todo").getArray()), rs.getString("source"), rs.getString("source_reason"));
    }

    private static String branchName(String branch) {
        return switch (branch) { case "IN" -> "Entrée"; case "OUT" -> "Sortie"; default -> "Transfert"; };
    }

    private static String proofName(String proof) {
        return switch (proof) {
            case "BANK" -> "Vu en banque";
            case "PAPER" -> "Pièce ou reçu";
            case "ROAD" -> "En route";
            case "CANCELLED" -> "Contre-passé";
            default -> "Sans preuve";
        };
    }

    private static String sourceName(String source) {
        return switch (source) {
            case null -> null;
            case "INVOICE" -> "Facture";
            case "TICKET" -> "Ticket de caisse";
            case "GAP" -> "Comptage de caisse";
            case "SUBCONTRACT" -> "Compte du sous-traitant";
            case "DELIVERY" -> "Bon de livraison";
            case "ORDER" -> "Commande";
            case "PAPER" -> "Document joint";
            case "REASON" -> "Sans document, raison écrite";
            default -> "Sans document";
        };
    }

    private static String todoName(String code) {
        return switch (code) { case "PROOF" -> "preuve"; case "NATURE" -> "nature"; case "PARTY" -> "tiers"; default -> "chantier"; };
    }
}
