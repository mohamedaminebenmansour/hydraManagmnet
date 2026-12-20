package tn.hydra.cash.alert;

import java.math.BigDecimal;

/** The kinds of money alerts (T29, D159), the most serious first. limit: the default of a company that changed nothing. */
public enum AlertKind {

    GAP(true, null, true),
    NEGATIVE(true, null, false),
    LOW(true, null, false),
    STATEMENT(false, 15, true),
    UNSEEN(false, 5, true),
    NOT_COUNTED(false, 7, false),
    NO_PAPER(false, 7, false),
    ADVANCE(false, 30, true),
    /** T30 (TB8, doc 50 A12): a chantier paid more than it received, beyond this amount in TND. The gérant follows it. */
    SITE_CASH(false, 20000, true),
    /** Said in the payment form, before the payment: afterwards nobody can repair it. */
    CASH_LIMIT(false, 5000, false);

    final boolean red;
    final BigDecimal limit;
    /** Speaks of the bank or of the whole company: its responsible person must see the bank accounts. */
    final boolean bank;

    AlertKind(boolean red, Integer limit, boolean bank) {
        this.red = red;
        this.limit = limit == null ? null : BigDecimal.valueOf(limit);
        this.bank = bank;
    }

    boolean inDays() { return limit != null && !inTnd(); }

    /** The limit is an amount, not a number of days. */
    boolean inTnd() { return this == CASH_LIMIT || this == SITE_CASH; }

    /** The holder of the box repairs these two, unless the company chose someone. */
    boolean holders() { return this == NOT_COUNTED || this == NO_PAPER; }
}
