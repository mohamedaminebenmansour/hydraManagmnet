package tn.hydra.market;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.market.BillLife.Kind;
import tn.hydra.market.ExpectedMoney.Expected;
import tn.hydra.market.MarketAccess.Header;
import tn.hydra.market.MarketBills.Bill;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** T191 (docs/modules/letter/relancer.md RL4): the décomptes whose day of payment went by. The amounts are those of « On nous doit », the days those of the market page; nothing is calculated here. */
@Service
public class LateBills {

    /** filed: null when nobody said that it was filed. since: the day that went by. answer: that day was the one of the client's answer, not yet the one of the money. */
    public record Late(UUID billId, int number, LocalDate billDay, LocalDate filed, LocalDate since, boolean answer, BigDecimal left, UUID marketId, String market, UUID projectId, String projectName, UUID partyId, String partyName) {}

    private final MarketAccess access;
    private final MarketBills bills;
    private final MarketComing coming;

    public LateBills(MarketAccess access, MarketBills bills, MarketComing coming) {
        this.access = access;
        this.bills = bills;
        this.coming = coming;
    }

    @Transactional(readOnly = true)
    public List<Late> of(AppUser me, LocalDate today) {
        Map<UUID, Expected> money = new HashMap<>();
        for (Expected e : coming.all(me, today)) if (e.kind() == ExpectedMoney.Kind.BILL) money.put(e.refId(), e);
        List<Late> out = new ArrayList<>();
        for (Header h : access.headers(me, MarketAccess.READ)) {
            for (Bill b : bills.billsOf(me, h)) {
                Expected e = b.id() == null || b.number() == null ? null : money.get(b.id());
                LocalDate since = e == null ? null : since(e, b, today);
                if (since != null) out.add(new Late(b.id(), b.number(), b.day(), BillLife.dayOf(MarketBills.steps(b.steps()), Kind.FILED), since, answer(e, b), e.amount(), h.id(), h.reference(), h.projectId(), h.projectName(), h.partyId(), h.partyName()));
            }
        }
        return out;
    }

    /** What a person said counts first; else the first of the two days that went by: the delay of the contract, the real delay of this client. Filed without an answer: the money first, else his answer. A bill he sent back is on our side. */
    private static LocalDate since(Expected e, Bill b, LocalDate today) {
        if ("RETURNED".equals(b.state().code())) return null;
        LocalDate passed = e.when().passed(), due = b.state().lateDays() > 0 ? b.state().due() : null;
        if (e.when().said()) return passed;
        if (due == null) return passed;
        return passed == null || !"FILED".equals(b.state().code()) && due.isBefore(passed) ? due : passed;
    }

    private static boolean answer(Expected e, Bill b) { return "FILED".equals(b.state().code()) && e.when().passed() == null; }
}
