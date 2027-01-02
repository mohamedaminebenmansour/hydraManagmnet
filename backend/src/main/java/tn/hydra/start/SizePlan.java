package tn.hydra.start;

import tn.hydra.cash.circuit.PayCircuit;
import tn.hydra.guard.Control;
import tn.hydra.guard.Control.Mode;
import tn.hydra.process.chain.CompanySize;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * T157 (ME-5): what one press on a size writes: who decides of an order and of a request (T163, T164), who approves a payment (T156), how strict the
 * controls are, and which roles a person must hold. A starting point: each one is changed afterwards on its own page.
 * No size blocks more than the first day, and none makes money leave alone.
 */
enum SizePlan {
    /** The assistant checks and pays the small amounts, the gérant the rest. Who buys is not who pays: here the gérant orders. */
    PETITE(CompanySize.PETITE, PayCircuit.SOUPLE, null, 1000, List.of("OWNER", "FINANCE", "CHEF_CHANTIER"), List.of(Control.SUB_OVER)),
    MOYENNE(CompanySize.MOYENNE, PayCircuit.EQUILIBREE, 1000, 10000, List.of("OWNER", "FINANCE", "ACHAT", "CHEF_PROJET", "CHEF_CHANTIER", "MAGASIN"),
            List.of(Control.ORDER_DUPLICATE, Control.PAY_SAME)),
    STRUCTUREE(CompanySize.STRUCTUREE, PayCircuit.EQUILIBREE, 1000, 10000,
            List.of("OWNER", "DIRECTION", "FINANCE", "ACHAT", "CHEF_PROJET", "CONDUCTEUR", "CHEF_CHANTIER", "MAGASIN"),
            List.of(Control.ORDER_DUPLICATE, Control.PAY_SAME, Control.ORDER_SUPPLIER, Control.ORDER_PRICE, Control.ORDER_OVER_MARKET, Control.ORDER_NOT_AGREED, Control.DELIVERY_INVOICED,
                    Control.INVOICE_CLOSED_MONTH, Control.SUB_NOT_SIGNED, Control.SIGNED_DIFFERENT));

    final CompanySize size;
    final PayCircuit pay;
    /** null: this circuit has one limit only. */
    final BigDecimal financeUpTo;
    final BigDecimal ownerAbove;
    final List<String> roles;
    /** The controls that ask a reason, whatever the first day says. */
    final List<Control> reasons;

    SizePlan(CompanySize size, PayCircuit pay, Integer financeUpTo, int ownerAbove, List<String> roles, List<Control> reasons) {
        this.size = size;
        this.pay = pay;
        this.financeUpTo = financeUpTo == null ? null : BigDecimal.valueOf(financeUpTo);
        this.ownerAbove = BigDecimal.valueOf(ownerAbove);
        this.roles = roles;
        this.reasons = reasons;
    }

    static SizePlan of(String code) {
        for (SizePlan p : values()) if (p.size.name().equals(code)) return p;
        return null;
    }

    Map<Control, Mode> modes() {
        Map<Control, Mode> out = new EnumMap<>(Control.class);
        for (Control c : Control.values()) out.put(c, reasons.contains(c) ? Mode.REASON : c.firstDay());
        return out;
    }
}
