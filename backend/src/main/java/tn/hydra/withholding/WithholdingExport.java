package tn.hydra.withholding;

import org.springframework.stereotype.Component;
import tn.hydra.common.ExcelTable;
import tn.hydra.withholding.WithholdingQuery.Line;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** « Exporter Excel » of the payments with a tax withheld: what a person copies on TEJ, with the filters of the screen and a total line. */
@Component
public class WithholdingExport {

    private static final String[] HEAD = {"Date du paiement", "Opération", "Fournisseur", "Matricule fiscal", "Chantier", "Facture", "Retenue", "Taux (%)", "Montant réglé", "Base", "Retenue (TND)",
            "Net payé", "État", "N° d'attestation", "Date de l'attestation"};

    private final WithholdingQuery query;

    public WithholdingExport(WithholdingQuery query) {
        this.query = query;
    }

    byte[] write(UUID org, String month, String state, String q) { return ExcelTable.write(Map.of("Retenues à la source", table(org, month, state, q))); }

    /** Also a sheet of the month of the accountant (T207). */
    public ExcelTable.Table table(UUID org, String month, String state, String q) {
        String text = plain(q);
        WithholdingQuery.Register register = query.register(org);
        Set<UUID> wrong = register.wrong().stream().map(WithholdingQuery.WrongPaper::id).collect(Collectors.toSet());
        List<Line> lines = register.lines().stream().filter(l -> month == null || month.isBlank() || l.date().toString().startsWith(month))
                .filter(l -> state == null || state.isBlank() || state.equals(state(l, wrong))).filter(l -> plain(l.party() + " " + l.invoice() + " " + l.number() + " " + l.certificate()).contains(text)).toList();
        List<Object[]> rows = new ArrayList<>(lines.stream().map(l -> new Object[] {l.date(), l.number(), l.party(), l.taxId(), l.project(), l.invoice(), l.rule(), l.rate(), l.settled(), l.base(), l.amount(),
                l.settled().subtract(l.amount()), words(state(l, wrong)), l.certificate(), l.certificateOn()}).toList());
        Set<UUID> shown = register.lines().stream().map(Line::certificateId).collect(Collectors.toSet());                    // a paper whose payments are all cancelled has no line left
        if (state == null || state.isBlank() || state.equals("WRONG")) register.wrong().stream().filter(w -> !shown.contains(w.id()))
                .filter(w -> month == null || month.isBlank() || w.month().equals(month)).filter(w -> plain(w.party() + " " + w.number()).contains(text))
                .forEach(w -> rows.add(new Object[] {null, null, w.party(), w.taxId(), null, null, null, null, null, null, null, null, words("WRONG"), w.number(), w.issuedOn()}));
        rows.add(new Object[] {"Total", null, null, null, null, null, null, null, sum(lines, Line::settled), sum(lines, Line::base), sum(lines, Line::amount), sum(lines, l -> l.settled().subtract(l.amount())), null, null, null});
        return new ExcelTable.Table(HEAD, rows);
    }

    /** Same codes as the screen (withholding.api.ts). */
    static String state(Line l, Set<UUID> wrong) {
        return l.certificateId() != null && wrong.contains(l.certificateId()) ? "WRONG" : "IN_PROGRESS".equals(l.state()) ? "WAITING" : l.certificateId() != null || l.amount().signum() == 0 ? "DONE" : l.late() ? "LATE" : "TO_GIVE";
    }

    private static String words(String state) {
        return switch (state) {
            case "WAITING" -> "Paiement en validation";
            case "DONE" -> "Attestation faite";
            case "WRONG" -> "Attestation à refaire";
            case "LATE" -> "Attestation en retard";
            default -> "Attestation à faire";
        };
    }

    private static BigDecimal sum(List<Line> lines, Function<Line, BigDecimal> f) { return lines.stream().map(f).reduce(BigDecimal.ZERO, BigDecimal::add); }

    private static String plain(String s) { return s == null ? "" : Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT).trim(); }
}
