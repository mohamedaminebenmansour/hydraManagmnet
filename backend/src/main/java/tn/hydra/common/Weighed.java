package tn.hydra.common;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * T412 (docs/modules/market/egal.md): one contract put on the scales, whatever the contract: what the chantier accepted beside what its papers say, and what the papers ask beside the money.
 * draft: the number of the paper being written, null when there is none.
 */
public record Weighed(UUID id, boolean client, String name, String reference, Integer draft, List<Line> lines, List<String> outside, Money money) {

    /** site: accepted on the chantier until the day, starting position included, null = the chantier cannot say it. papers: the cumul of the papers until the same day. unnamed: accepted without saying who did it. price: of one unit, without tax when the contract is so. */
    public record Line(String label, String unit, BigDecimal site, BigDecimal papers, BigDecimal unnamed, BigDecimal price) {}

    /** Today, all papers together. due: what the papers ask, retention out. moved: paid or received. inCircuit: asked, not paid yet. ahead: an advance that the contract repays later. toDecide: linked to this contract, nobody said if it is deducted. */
    public record Money(BigDecimal due, BigDecimal moved, BigDecimal inCircuit, BigDecimal ahead, BigDecimal left, BigDecimal retention, BigDecimal toDecide, int toDecideCount, LocalDate lastPaper) {}
}
