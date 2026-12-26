package tn.hydra.subcontract;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/** T177 (docs/modules/subcontract/contrat-faits.md CF9, CF10): the days of a contract and what a late day costs. Calculation only, no database. */
public final class ContractClock {

    /** Days added and accepted, both ends included. */
    public record Range(LocalDate first, LocalDate last) {}

    /** firstEnd: before any day added. added: days that count, each once. left: 0 on the last day, negative after it. late: 0 when he is on time. finished: received. */
    public record Clock(LocalDate start, LocalDate firstEnd, LocalDate end, int added, long left, long late, boolean finished) {}

    /** One level: from this number of late days, this % of the guarantee. */
    public record Level(int from, BigDecimal rate) {}

    /** amount null: it cannot be calculated, and words says why. 0: late, and the contract takes nothing yet. */
    public record Cost(BigDecimal amount, String words) {}

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final Pattern LEVEL = Pattern.compile("(\\d{1,3}) j : (\\d{1,3}(?:,\\d{1,2})?) %");
    static final int MOST_LEVELS = 6;

    private ContractClock() {}

    /** The first day counts: 1 March with 40 days ends on 9 April. */
    public static Clock read(LocalDate start, int days, List<Range> added, LocalDate received, LocalDate today) {
        TreeSet<LocalDate> plus = new TreeSet<>();
        for (Range r : added) for (LocalDate d = r.first(); !d.isAfter(r.last()); d = d.plusDays(1)) if (!d.isBefore(start)) plus.add(d);
        LocalDate firstEnd = start.plusDays(days - 1L), end = firstEnd.plusDays(plus.size());
        boolean finished = received != null && !received.isAfter(today);
        long left = ChronoUnit.DAYS.between(finished ? received : today, end);
        return new Clock(start, firstEnd, end, plus.size(), left, Math.max(0, -left), finished);
    }

    /** « 10 j : 2 % · 20 j : 4 % », the way it is kept and shown. */
    static String write(List<Level> levels) {
        return levels.stream().map(l -> l.from() + " j : " + l.rate().stripTrailingZeros().toPlainString().replace('.', ',') + " %").collect(Collectors.joining(" · "));
    }

    static List<Level> levels(String text) {
        List<Level> out = new java.util.ArrayList<>();
        Matcher m = LEVEL.matcher(text == null ? "" : text);
        while (m.find()) out.add(new Level(Integer.parseInt(m.group(1)), new BigDecimal(m.group(2).replace(',', '.'))));
        return out;
    }

    /** way: DAY_AMOUNT (rate TND per day), DAY_RATE (rate ‰ of the contract per day) or LEVELS (% of the guarantee). capPct null: no cap is written. */
    public static Cost cost(String way, BigDecimal rate, List<Level> levels, BigDecimal capPct, long late, BigDecimal contract, BigDecimal retentionRate) {
        if (late <= 0) return new Cost(money(BigDecimal.ZERO), "Pas de retard.");
        String days = late + (late == 1 ? " jour" : " jours") + " de retard";
        BigDecimal amount;
        String words;
        if ("LEVELS".equals(way)) {
            Level at = levels.stream().filter(l -> l.from() <= late).reduce((a, b) -> b).orElse(null);
            if (at == null) return new Cost(money(BigDecimal.ZERO), days + ", moins que le premier palier (" + levels.getFirst().from() + " jours) : rien.");
            BigDecimal guarantee = money(contract.multiply(retentionRate).divide(HUNDRED));
            if (guarantee.signum() == 0) return new Cost(null, days + " : le palier est une part de la garantie, et ce contrat n'a pas de garantie.");
            amount = money(guarantee.multiply(at.rate()).divide(HUNDRED));
            words = days + ", palier « " + write(List.of(at)) + " » de la garantie (" + SubcontractWords.tnd(guarantee) + ")";
        } else if ("DAY_RATE".equals(way)) {
            amount = money(contract.multiply(rate).multiply(BigDecimal.valueOf(late)).divide(new BigDecimal("1000")));
            words = days + " × " + ContractProofs.rate(rate) + " ‰ de " + SubcontractWords.tnd(contract);
        } else {
            amount = money(rate.multiply(BigDecimal.valueOf(late)));
            words = days + " × " + SubcontractWords.tnd(rate);
        }
        if (capPct != null) {
            BigDecimal most = money(contract.multiply(capPct).divide(HUNDRED));
            if (amount.compareTo(most) > 0) return new Cost(most, words + ", limité à " + ContractProofs.rate(capPct) + " % du contrat");
        }
        return new Cost(amount, words);
    }

    private static BigDecimal money(BigDecimal v) { return v.setScale(3, RoundingMode.HALF_UP); }
}
