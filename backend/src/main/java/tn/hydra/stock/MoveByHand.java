package tn.hydra.stock;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.common.BusinessRuleException;

import java.util.UUID;

/**
 * D248: a person takes back one move. The entry of a delivery goes back only with its whole delivery: alone, the stock would lose the articles while the order would
 * still say they are received.
 */
@Service
public class MoveByHand {

    private final JdbcTemplate jdbc;
    private final StockService stock;

    public MoveByHand(JdbcTemplate jdbc, StockService stock) {
        this.jdbc = jdbc;
        this.stock = stock;
    }

    @Transactional
    public StockService.MoveResponse reverse(Authentication auth, UUID moveId, StockService.ReverseRequest req) {
        if (!jdbc.queryForList("select 1 from stock_move where id = ? and bl_line_id is not null and reverses_id is null", moveId).isEmpty()) {
            throw new BusinessRuleException("MOVE_OF_DELIVERY", "Cette entrée vient d'une réception : ouvrez la réception et annulez-la, avec un motif. Le stock et la commande sont corrigés ensemble.");
        }
        if (!jdbc.queryForList("select 1 from holder_act where move_id = ? and twin_move_id is not null", moveId).isEmpty()) {
            throw new BusinessRuleException("MOVE_OF_LOAN", "Ce matériel a été donné d'un sous-traitant à un autre : annulez-le dans « Chez qui ? », pour corriger les deux comptes ensemble.");
        }
        return stock.reverse(auth, moveId, req);
    }
}
