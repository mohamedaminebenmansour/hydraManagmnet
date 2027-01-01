package tn.hydra.report;

import tn.hydra.field.ReportPeriod;
import tn.hydra.field.SiteMonth.Work;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** T376: the columns of « Travaux faits », the same on the page, in the PDF and in the Excel. */
public enum ReportColumn {

    NUMBER("N° de prix"), ARTICLE("Article"), UNIT("Unité"), PLANNED("Prévu"), BEFORE("Avant"), DONE("Fait"), SINCE("Depuis le début"), LEFT("Reste"), PART("% fait");

    public static final List<ReportColumn> USUAL = List.of(NUMBER, ARTICLE, UNIT, PLANNED, BEFORE, DONE, SINCE, PART);

    private final String label;

    ReportColumn(String label) { this.label = label; }

    /** The word of HYDRA, without a period: « Fait » for what the report covers. */
    public String label() { return label; }

    public String label(ReportPeriod period) {
        return this != DONE ? label : ReportPeriod.DAY.equals(period.kind()) ? "Ce jour" : ReportPeriod.WEEK.equals(period.kind()) ? "Cette semaine" : "Ce mois";
    }

    /** A text, a number, or null when HYDRA does not know it. Nothing is invented: an article out of the bordereau has no « Prévu », no « Reste » and no « % fait ». */
    public Object of(Work w) {
        boolean planned = w.planned() != null && w.planned().signum() > 0;
        return switch (this) {
            case NUMBER -> w.number();
            case ARTICLE -> w.article();
            case UNIT -> w.unit();
            case PLANNED -> w.planned();
            case BEFORE -> w.since().subtract(w.month());
            case DONE -> w.month();
            case SINCE -> w.since();
            case LEFT -> planned ? w.planned().subtract(w.since()) : null;
            case PART -> planned ? w.since().multiply(BigDecimal.valueOf(100)).divide(w.planned(), 1, RoundingMode.HALF_UP) : null;
        };
    }

    public boolean number() { return this != NUMBER && this != ARTICLE && this != UNIT; }
}
