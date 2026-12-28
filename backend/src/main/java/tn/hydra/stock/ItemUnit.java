package tn.hydra.stock;

import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.WordMatch;
import tn.hydra.stock.domain.StockItem;

/** T297: an article has one unit, written on its page. Six bars and a hundred metres are never added together. */
public final class ItemUnit {

    private ItemUnit() {}

    /** « M³ », « m3 » and « m 3 » are one unit. Two words are never said to be the same unit. */
    public static String key(String unit) {
        return unit == null ? "" : WordMatch.plain(unit.replace('²', '2').replace('³', '3')).replaceAll("[\\s.]+", "");
    }

    /** The unit of the article. written: what the paper or the person says; null or empty = the same. */
    public static String of(StockItem item, String written) {
        String unit = item.getUom();
        if (!key(written).isEmpty() && !key(written).equals(key(unit))) {
            throw new BusinessRuleException("ITEM_OTHER_UNIT", "« " + item.getName() + " » se compte en " + unit + ", pas en " + written.trim() + " : écrivez la quantité en " + unit
                    + ". Si l'unité de l'article est fausse, corrigez-la d'abord dans le catalogue.");
        }
        return unit;
    }
}
