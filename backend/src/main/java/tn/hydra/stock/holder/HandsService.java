package tn.hydra.stock.holder;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.BadRequestException;
import tn.hydra.stock.StockService;
import tn.hydra.user.AppUser;

/**
 * T144 (EM3, EM4, EM6): material comes back from a subcontractor, or a person says what became of it. One act = one move of the ledger, with all its rules. No act takes money from him:
 * « à sa charge » is only proposed on his account, where a person decides (ST7).
 */
@Service
public class HandsService {

    /** kind: RETURN (toLocationId), OFFCUT, LOSS, OWED (reason). id: made by the screen, so a bad network never writes it twice. */
    public record NewAct(UUID id, UUID itemId, String kind, BigDecimal quantity, LocalDate day, UUID toLocationId, String reason) {}

    private final JdbcTemplate jdbc;
    private final HandsQuery query;
    private final StockService stock;
    private final PaperFiles papers;
    private final EventLogService audit;
    private final EntityManager em;

    public HandsService(JdbcTemplate jdbc, HandsQuery query, StockService stock, PaperFiles papers, EventLogService audit, EntityManager em) {
        this.jdbc = jdbc;
        this.query = query;
        this.stock = stock;
        this.papers = papers;
        this.audit = audit;
        this.em = em;
    }

    @Transactional
    public void act(Authentication auth, UUID holderId, NewAct a, MultipartFile paper) {
        AppUser me = query.me(auth);
        if (a == null || a.id() == null || a.itemId() == null || a.kind() == null || !List.of("RETURN", "OFFCUT", "LOSS", "OWED").contains(a.kind())) {
            throw new BadRequestException("HANDS_INVALID", "Choisissez le matériel et ce qu'il est devenu.");
        }
        boolean back = "RETURN".equals(a.kind());
        if (!back && auth.getAuthorities().stream().noneMatch(g -> "PERM_STOCK_CONFIRM".equals(g.getAuthority()))) throw new AccessDeniedException("STOCK_CONFIRM");
        HandsQuery.Head h = query.head(me, holderId, back ? "STOCK_MOVE" : "STOCK_CONFIRM");
        jdbc.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 144))", holderId.toString());      // two acts on one account, one after the other
        if (!jdbc.queryForList("select 1 from holder_act where id = ? and org_id = ? and created_by = ?", a.id(), me.getOrgId(), me.getId()).isEmpty()) return;
        LocalDate today = LocalDate.now(ZoneId.of("Africa/Tunis")), day = a.day() == null ? today : a.day();
        if (day.isAfter(today)) throw new BadRequestException("HANDS_DAY", "Choisissez un jour déjà passé, ou aujourd'hui.");
        if (a.quantity() == null || a.quantity().signum() <= 0 || a.quantity().stripTrailingZeros().scale() > 3) throw new BadRequestException("HANDS_QUANTITY", "Écrivez une quantité plus grande que 0.");
        String reason = a.reason() == null || a.reason().isBlank() ? null : a.reason().trim();
        if (reason != null && reason.length() > 300) throw new BadRequestException("HANDS_REASON", "L'explication a 300 lettres au plus.");
        if (!back && (reason == null || reason.length() < 3)) throw new BadRequestException("HANDS_REASON", "Écrivez l'explication : elle reste sur son compte.");
        if (back && (a.toLocationId() == null || jdbc.queryForList("select 1 from stock_location where id = ? and org_id = ? and active and (type = 'CENTRAL' or type = 'SITE' and project_id = ?)",
                a.toLocationId(), me.getOrgId(), h.project()).isEmpty())) {
            throw new BadRequestException("HANDS_STORE", "Choisissez le dépôt où le matériel revient.");
        }
        BigDecimal has = jdbc.queryForList("select balance_qty from stock_balance where location_id = ? and item_id = ?", BigDecimal.class, holderId, a.itemId()).stream().findFirst().orElse(BigDecimal.ZERO);
        if (a.quantity().compareTo(has) > 0) throw new BusinessRuleException("HANDS_TOO_MUCH", "Il n'a que " + HandsQuery.number(has) + " de ce matériel à son nom.");
        BigDecimal left = query.toExplain(me.getOrgId(), holderId, a.itemId());
        if (!back && left != null && a.quantity().compareTo(left) > 0) {
            throw new BusinessRuleException("HANDS_NOTHING_LEFT", left.signum() <= 0 ? "Il ne reste rien à expliquer pour ce matériel." : "Il reste " + HandsQuery.number(left) + " à expliquer, pas plus.");
        }
        UUID move = stock.postMove(auth, new StockService.PostMoveRequest(back ? "TRANSFER" : "OUT", a.quantity(), null, day, holderId, back ? a.toLocationId() : null, a.itemId(), null,
                back || "OWED".equals(a.kind()) ? h.party() : null, null, reason, null, null, null, h.project())).id();
        em.flush();
        UUID doc = paper == null || paper.isEmpty() ? null : papers.keep(auth, h.project(), "03_EXEC.PHOTOS", back ? "Matériel rendu" : "Matériel expliqué", DocType.PHOTO, paper);
        jdbc.update("insert into holder_act (id, org_id, location_id, item_id, kind, quantity, act_date, reason, document_id, move_id, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                a.id(), me.getOrgId(), holderId, a.itemId(), a.kind(), a.quantity(), day, reason, doc, move, me.getId());
        audit.log("STOCK_HOLDER_ACT", "stock_location", holderId, "{\"kind\":\"" + a.kind() + "\"}");
    }

    /** A mistake: the opposite move is written with its reason, and the line stays, said cancelled. Who may do the act may take it back. */
    @Transactional
    public void cancel(Authentication auth, UUID holderId, UUID moveId, String reason) {
        AppUser me = query.me(auth);
        String kind = jdbc.queryForList("select kind from holder_act where move_id = ? and location_id = ? and org_id = ?", String.class, moveId, holderId, me.getOrgId()).stream().findFirst()
                .orElseThrow(() -> new BusinessRuleException("HANDS_NOT_HERE", "Cette ligne s'annule là où elle a été écrite : la réception, ou la sortie."));
        if (!"RETURN".equals(kind) && auth.getAuthorities().stream().noneMatch(g -> "PERM_STOCK_CONFIRM".equals(g.getAuthority()))) throw new AccessDeniedException("STOCK_CONFIRM");
        query.head(me, holderId, "RETURN".equals(kind) ? "STOCK_MOVE" : "STOCK_CONFIRM");
        if (reason == null || reason.trim().length() < 3) throw new BadRequestException("HANDS_REASON", "Écrivez pourquoi vous annulez.");
        stock.reverse(auth, moveId, new StockService.ReverseRequest(reason.trim()));
        audit.log("STOCK_HOLDER_ACT_CANCELLED", "stock_location", holderId, "{\"kind\":\"" + kind + "\"}");
    }
}
