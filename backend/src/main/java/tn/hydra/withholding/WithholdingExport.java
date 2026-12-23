package tn.hydra.withholding;

import org.springframework.stereotype.Component;
import tn.hydra.common.ExcelTable;
import tn.hydra.withholding.WithholdingQuery.Line;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Function;

/** « Exporter Excel » of the payments with a tax withheld: what a person copies on TEJ, with the filters of the screen and a total line. */
@Component
public class WithholdingExport {

    private static final String[] HEAD = {"Date du paiement", "Opération", "Fournisseur", "Matricule fiscal", "Chantier", "Facture", "Retenue", "Taux (%)", "Montant réglé", "Base", "Retenue (TND)",
            "Net payé", "État", "N° d'attestation", "Date de l'attestation"};

    private final WithholdingQuery query;

    public WithholdingExport(WithholdingQuery query) {
        this.query = query;
    }

    byte[] write(UUID org, String month, String state, String q) {
        String text = plain(q);
        List<Line> lines = query.register(org).lines().stream().filter(l -> month == null || month.isBlank() || l.date().toString().startsWith(month))
                .filter(l -> state == null || state.isBlank() || state.equals(state(l))).filter(l -> plain(l.party() + " " + l.invoice() + " " + l.number() + " " + l.certificate()).contains(text)).toList();
        List<Object[]> rows = new ArrayList<>(lines.stream().map(l -> new Object[] {l.date(), l.number(), l.party(), l.taxId(), l.project(), l.invoice(), l.rule(), l.rate(), l.settled(), l.base(), l.amount(),
                l.settled().subtract(l.amount()), words(state(l)), l.certificate(), l.certificateOn()}).toList());
        rows.add(new Object[] {"Total", null, null, null, null, null, null, null, sum(lines, Line::settled), sum(lines, Line::base), sum(lines, Line::amount), sum(lines, l -> l.settled().subtract(l.amount())), null, null, null});
        return ExcelTable.write("Retenues à la source", HEAD, rows);
    }

    /** Same codes as the screen (withholding.api.ts). */
    static String state(Line l) {
        return "IN_PROGRESS".equals(l.state()) ? "WAITING" : l.certificateId() != null || l.amount().signum() == 0 ? "DONE" : l.late() ? "LATE" : "TO_GIVE";
    }

    private static String words(String state) {
        return switch (state) {
            case "WAITING" -> "Paiement en validation";
            case "DONE" -> "Attestation faite";
            case "LATE" -> "Attestation en retard";
            default -> "Attestation à faire";
        };
    }

    private static BigDecimal sum(List<Line> lines, Function<Line, BigDecimal> f) { return lines.stream().map(f).reduce(BigDecimal.ZERO, BigDecimal::add); }

    private static String plain(String s) { return s == null ? "" : Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).trim(); }
}
