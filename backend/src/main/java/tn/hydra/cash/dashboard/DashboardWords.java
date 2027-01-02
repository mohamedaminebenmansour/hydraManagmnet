package tn.hydra.cash.dashboard;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * T30, rules TB2 and TB3: the sentence before the figures and the months compared. Pure Java, written rules only (D160):
 * the same figures always give the same words, and every word speaks of a figure shown on the page.
 */
public final class DashboardWords {

    private static final Locale FR = Locale.FRANCE;
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    /** A statement older than this is said in the sentence (the green of doc 50 §3.3). */
    static final int FRESH_DAYS = 7;

    private DashboardWords() {}

    /** TB3: from the 1st to today, and the same days of the month before (capped at its last day). */
    record Period(LocalDate from, LocalDate to, LocalDate beforeFrom, LocalDate beforeTo) {
        static Period of(LocalDate today) {
            YearMonth before = YearMonth.from(today).minusMonths(1);
            return new Period(today.withDayOfMonth(1), today, before.atDay(1), before.atDay(Math.min(today.getDayOfMonth(), before.lengthOfMonth())));
        }
    }

    /** What the company sentence needs, nothing more. */
    record CompanyFacts(BigDecimal available, boolean countFirst, String oldestBank, LocalDate oldestStatement, boolean anyBank,
                        int decisions, BigDecimal biggest, BigDecimal toPay, long late, int red, List<String> shortSites, LocalDate today) {}

    static List<String> company(CompanyFacts f) {
        List<String> out = new ArrayList<>();
        if (f.countFirst()) out.add("Comptez votre caisse pour voir l'argent disponible.");
        else if (f.available() != null) {
            String s = "Argent disponible : " + money(f.available()) + " TND.";
            if (f.anyBank() && f.oldestStatement() == null) s += " " + f.oldestBank() + " n'a encore aucun relevé : son solde n'est pas prouvé.";
            else if (f.anyBank() && ChronoUnit.DAYS.between(f.oldestStatement(), f.today()) > FRESH_DAYS)
                s += " Relevé le plus ancien : " + f.oldestBank() + ", " + ago(f.oldestStatement(), f.today()) + ".";
            out.add(s);
        }
        if (f.decisions() == 0) out.add("Aucune décision ne vous attend.");
        else {
            String s = f.decisions() == 1 ? "1 décision vous attend" : f.decisions() + " décisions vous attendent";
            if (f.biggest() != null && f.biggest().signum() > 0) s += (f.decisions() == 1 ? " : " : ", la plus grosse : ") + money(f.biggest()) + " TND";
            out.add(s + ".");
        }
        if (f.toPay() != null && f.toPay().signum() > 0) {
            String s = "À payer sous 7 jours : " + money(f.toPay()) + " TND";
            if (f.late() > 0) s += f.late() == 1 ? ", dont 1 facture en retard" : ", dont " + f.late() + " factures en retard";
            out.add(s + ".");
        }
        if (f.red() > 0) out.add(f.red() == 1 ? "1 alerte rouge à régler." : f.red() + " alertes rouges à régler.");
        if (!f.shortSites().isEmpty()) {
            int n = f.shortSites().size();
            out.add((n == 1 ? "1 chantier a payé" : n + " chantiers ont payé") + " plus qu'encaissé au-delà de la limite : "
                    + String.join(", ", f.shortSites().subList(0, Math.min(3, n))) + (n > 3 ? "…" : "") + ".");
        }
        return out;
    }

    /** What the chantier sentence needs; a null figure is one the person may not read. */
    static List<String> site(BigDecimal in, BigDecimal out, BigDecimal market, Integer committedPercent, boolean seesCost, BigDecimal limit, boolean alert) {
        List<String> words = new ArrayList<>();
        if (in != null && out != null) {
            if (in.signum() == 0 && out.signum() == 0) words.add("Aucun argent n'est encore passé par ce chantier.");
            else {
                BigDecimal b = in.subtract(out);
                words.add("Encaissé − payé : " + signed(b) + " TND : " + (b.signum() >= 0 ? "le chantier vit de son argent." : "le chantier vit de l'argent de la société."));
            }
            if (alert && limit != null) words.add("C'est au-delà de la limite de " + money(limit) + " TND fixée par la société.");
        }
        if (seesCost) {
            if (market == null) words.add("Le montant du marché n'est pas rempli : la part engagée ne peut pas être calculée.");
            else if (committedPercent != null) words.add("Engagé : " + committedPercent + " % du marché.");
        }
        return words;
    }

    /** T43: what the clients owe, at the end of the company sentence. */
    static String owed(BigDecimal amount, int markets) {
        return "On nous doit : " + money(amount) + " TND sur " + (markets == 1 ? "1 marché client." : markets + " marchés clients.");
    }

    /** T43: the client and the margin, at the end of the chantier sentence. The margin always says its day. */
    static List<String> client(ClientMargin.Client c, BigDecimal owed) {
        List<String> words = new ArrayList<>();
        if (c.position().left().signum() > 0) words.add("Le client doit encore " + money(c.position().left()) + " TND.");
        if (owed != null && owed.signum() > 0) {      // T451 (CF10): the other side of the same chantier, beside it
            BigDecimal rest = c.position().left().max(BigDecimal.ZERO).subtract(owed);
            words.add("Vous devez " + money(owed) + " TND à vos fournisseurs et sous-traitants." + (rest.signum() < 0 ? " Il manque " + money(rest.negate()) + " TND pour tout payer avec cet argent." : ""));
        }
        ClientMargin.Margin m = c.margin();
        if (m != null) words.add("Marge " + (m.since() == null ? "au " : "du " + day(m.since()) + " au ") + day(m.asOf()) + " : " + signed(m.amount()) + " TND HT" + (m.percent() == null ? "" : ", " + (m.percent() < 0 ? "−" : "")
                + Math.abs(m.percent()) + " % des travaux décomptés") + ".");
        return words;
    }

    public static String money(BigDecimal a) {
        DecimalFormat f = new DecimalFormat("#,##0.000", DecimalFormatSymbols.getInstance(FR));
        // A real minus sign: a hyphen reads as a dash on paper.
        return f.format(a.setScale(3, RoundingMode.HALF_UP)).replace('\u202f', '\u00a0').replace('-', '\u2212');
    }

    static String signed(BigDecimal a) {
        return (a.signum() > 0 ? "+" : a.signum() < 0 ? "−" : "") + money(a.abs());
    }

    public static String day(LocalDate d) {
        return d == null ? "" : d.format(DAY);
    }

    static String monthName(YearMonth m) {
        return m.getMonth().getDisplayName(TextStyle.FULL, FR) + " " + m.getYear();
    }

    static String ago(LocalDate d, LocalDate today) {
        long n = ChronoUnit.DAYS.between(d, today);
        return n <= 0 ? "aujourd'hui" : n == 1 ? "hier" : "il y a " + n + " jours";
    }

    /** T244: said to the gérante while the works can still change; the worst first. Null when no chantier goes that way. */
    static String losses(java.util.Map<String, BigDecimal> byName) {
        var worst = byName.entrySet().stream().min(java.util.Map.Entry.comparingByValue());
        if (worst.isEmpty()) return null;
        int others = byName.size() - 1;
        return "À ce rythme, " + worst.get().getKey() + " finira en perte : " + signed(worst.get().getValue()) + " TND HT"
                + (others == 0 ? "" : others == 1 ? ", et 1 autre chantier aussi" : ", et " + others + " autres chantiers aussi") + " (prévision).";
    }
}
