package tn.hydra.cash.ledger;

/**
 * T200 (INVENTED-MONTH.md F1, F2): an operation written by mistake and its reversal. Both stay in the history, and together they move nothing. The bank did not see them:
 * they are not « entrées » nor « sorties » of the month, and a line of the bank looks first at the other operations.
 */
public final class ReversedPair {

    /** The ids of both, when they are of the same month: in two months, each one moves the balance of its month. A transfer the bank sent back really moved: it stays. Parameter: org. */
    public static final String OF_ONE_MONTH = """
            (select unnest(array[a.id, b.id]) from cash_movement b join cash_movement a on a.id = b.reverses_id
              where b.org_id = ? and b.status = 'POSTED' and date_trunc('month', a.movement_date) = date_trunc('month', b.movement_date)
                and not exists (select 1 from bank_seen s where s.movement_id = b.id))
            """;

    /** An operation that is still true. m: cash_movement. */
    public static final String LIVE = "(m.reverses_id is null and not exists (select 1 from cash_movement r where r.reverses_id = m.id and r.status = 'POSTED'))";

    private ReversedPair() {}
}
