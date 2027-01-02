package tn.hydra.cash.operation;

import tn.hydra.guard.Control;

/**
 * T453 (docs/modules/cash/avertissements.md AV1): what is lost when nobody reads a warning of the money form. The greatest is shown first, the others are folded.
 * A new control of a payment that is not named here is a paper: it never hides a loss of money.
 */
final class Loss {

    static final int NONE = 0;
    /** A paper or a rule: it can be repaired after the payment. */
    static final int PAPER = 1;
    /** More than what is owed: the money is with somebody we know. */
    static final int TOO_MUCH = 2;
    /** Paid twice, or to the wrong account or person: nobody gives it back alone. */
    static final int GONE = 3;

    private Loss() {}

    /** A warning about an amount is about money; any other one is about a paper, until somebody says more. */
    static int of(String level, String icon) { return "INFO".equals(level) || "BLOCK".equals(level) ? NONE : "money".equals(icon) ? TOO_MUCH : PAPER; }

    static int of(Control c) {
        return switch (c) {
            case PAY_SAME, PAY_CHEQUE, PAY_PAPER, PAY_OTHER_PERSON, PAY_ACCOUNT, IN_SAME -> GONE;
            case PAY_CREDIT, PAY_OVER_DUE, THOUSAND, SUB_BEFORE_CLIENT, SUB_CONTESTED, SUB_MATERIAL_LEFT -> TOO_MUCH;
            default -> PAPER;
        };
    }
}
