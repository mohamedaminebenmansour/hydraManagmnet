package tn.hydra.purchase.delivery;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.exception.BadRequestException;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.purchase.BonLivraisonService;
import tn.hydra.stock.HolderPlaces;
import tn.hydra.stock.SitePlaces;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

/**
 * T143 (docs/modules/stock/suivi-materiel.md MV5 to MV9, MV29; D285): a delivery as it happened. The paper says a number, we count one, we refuse a part: what is accepted
 * enters the stock, and only that. The reception itself (order, cap, twice the same paper, moves) stays the one of {@link BonLivraisonService}.
 */
@Service
public class TrueDelivery {

    /** One of the two: a store, or a subcontractor of the chantier. */
    public record NewShare(UUID locationId, UUID partyId, BigDecimal quantity) {}

    /** counted null: « Conforme », the paper is right. A material « à compter » needs the number (MV6). */
    public record NewLine(UUID bcLineId, UUID itemId, String uom, BigDecimal onPaper, BigDecimal counted, BigDecimal refused, String reason, List<NewShare> shares) {}

    /** id: of the screen, the same delivery sent twice is one. locationId or partyId: where it went; signer: US or SUB with signerPartyId. draft: kept, nothing enters. above (T316): more than the order was really counted. */
    public record NewDelivery(UUID id, UUID projectId, UUID bcId, UUID locationId, UUID partyId, LocalDate day, String reference, String signer, UUID signerPartyId, String signerName,
                              String note, Boolean draft, Boolean above, List<NewLine> lines) {}

    private record Ready(NewLine asked, BigDecimal onPaper, BigDecimal refused, BigDecimal accepted, String reason, Map<UUID, BigDecimal> shares) {}

    private record Item(String name, boolean toCount) {}

    private static final int MAX_LINES = 100;

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final BonLivraisonService receipts;
    private final HolderPlaces holders;
    private final SitePlaces stores;
    private final PaperFiles papers;
    private final EntityManager em;

    public TrueDelivery(JdbcTemplate jdbc, AppUserRepository users, BonLivraisonService receipts, HolderPlaces holders, SitePlaces stores, PaperFiles papers, EntityManager em) {
        this.stores = stores;
        this.jdbc = jdbc;
        this.users = users;
        this.receipts = receipts;
        this.holders = holders;
        this.papers = papers;
        this.em = em;
    }

    @Transactional
    public UUID receive(Authentication auth, NewDelivery d, MultipartFile paper) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow(() -> new IllegalStateException("Unknown user"));
        if (d == null || d.id() == null || d.projectId() == null) throw new BadRequestException("DELIVERY_INVALID", "Choisissez le chantier.");
        jdbc.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 160))", d.id().toString());
        List<UUID> before = jdbc.queryForList("select id from bon_livraison where org_id = ? and sent_id = ? and created_by = ?", UUID.class, me.getOrgId(), d.id(), me.getId());
        if (!before.isEmpty()) return before.getFirst();
        if (!Boolean.TRUE.equals(jdbc.queryForObject("select exists (select 1 from project p where p.id = ? and p.org_id = ? and hydra_sees_project(p.id, ?, 'STOCK_MOVE'))", Boolean.class,
                d.projectId(), me.getOrgId(), me.getId()))) throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
        LocalDate today = LocalDate.now(ZoneId.of("Africa/Tunis")), day = d.day() == null ? today : d.day();
        if (day.isAfter(today)) throw new BadRequestException("DELIVERY_DAY", "Une livraison ne se dit pas à l'avance.");
        boolean his = "SUB".equals(d.signer());
        if (!his && d.signer() != null && !"US".equals(d.signer())) throw new BadRequestException("DELIVERY_SIGNER", "Dites qui a signé : nous, ou le sous-traitant.");
        if (his) holders.require(me, d.projectId(), d.signerPartyId());
        UUID main = place(me, d.projectId(), d.locationId(), d.partyId());
        List<Ready> lines = ready(me, d, main);

        UUID supplier = d.bcId() == null ? null : jdbc.queryForList("select supplier_party_id from purchase_order where id = ? and org_id = ? and supplier_party_id is not null", UUID.class,
                d.bcId(), me.getOrgId()).stream().findFirst().orElse(null);
        String ref = blank(d.reference(), 100);
        UUID document = paper == null || paper.isEmpty() ? null : papers.keep(auth, d.projectId(), "05_ACHAT.BL", "Bon de livraison" + (ref == null ? "" : " " + ref), DocType.BON_LIVRAISON, paper);
        List<Ready> entering = lines.stream().filter(l -> l.accepted().signum() > 0).toList();
        BonLivraisonService.BlResponse bl = receipts.create(auth, new BonLivraisonService.CreateBlRequest(d.projectId(), d.bcId(), supplier, ref, main, document, blank(d.note(), 500),
                entering.stream().map(l -> new BonLivraisonService.CreateBlLineRequest(l.asked().bcLineId(), l.asked().itemId(), l.accepted(), l.asked().uom(), null)).toList()), Boolean.TRUE.equals(d.above()));
        em.flush();
        jdbc.update("update bon_livraison set sent_id = ?, delivered_on = ?, signer = ?, signer_party_id = ?, signer_name = ? where id = ?",
                d.id(), day, his ? "SUB" : "US", his ? d.signerPartyId() : null, blank(d.signerName(), 80), bl.id());
        for (int i = 0; i < entering.size(); i++) said(me, bl.lines().get(i).id(), entering.get(i));
        for (Ready l : lines) if (l.accepted().signum() == 0) nothingAccepted(me, bl.id(), d.bcId(), l);
        em.clear();                 // written beside JPA: the reception reads its lines again
        if (!Boolean.TRUE.equals(d.draft())) receipts.post(auth, bl.id());
        em.flush();
        return bl.id();
    }

    private List<Ready> ready(AppUser me, NewDelivery d, UUID main) {
        if (d.lines() == null || d.lines().isEmpty() || d.lines().size() > MAX_LINES) throw new BadRequestException("LINES_REQUIRED", "Écrivez au moins un matériel arrivé.");
        List<Ready> out = new ArrayList<>();
        for (NewLine l : d.lines()) {
            if (l.itemId() == null) throw new BadRequestException("LINE_INVALID", "Une ligne n'a pas de matériel.");
            Item item = jdbc.query("select i.name, coalesce(f.to_count, false) from stock_item i left join item_family f on f.id = i.family_id where i.id = ? and i.org_id = ?",
                    (rs, n) -> new Item(rs.getString(1), rs.getBoolean(2)), l.itemId(), me.getOrgId()).stream().findFirst()
                    .orElseThrow(() -> new ResourceNotFoundException("BC_LINE_ITEM_NOT_FOUND", "Article introuvable dans cette organisation"));
            String name = "« " + item.name() + " » : ";
            if (l.counted() == null && l.onPaper() == null) throw new BadRequestException("BL_LINE_QTY_INVALID", name + "écrivez la quantité.");
            if (l.counted() == null && item.toCount()) throw new BadRequestException("DELIVERY_COUNT", name + "ce matériel se compte. Écrivez la quantité comptée.");
            BigDecimal onPaper = number(name, l.onPaper() == null ? l.counted() : l.onPaper()), counted = number(name, l.counted() == null ? l.onPaper() : l.counted()),
                    refused = number(name, l.refused() == null ? BigDecimal.ZERO : l.refused());
            if (refused.compareTo(counted) > 0) throw new BadRequestException("DELIVERY_REFUSED", name + "on ne refuse pas plus que ce qui est arrivé.");
            String reason = refused.signum() == 0 ? null : blank(l.reason(), 200);
            if (refused.signum() > 0 && reason == null) throw new BadRequestException("DELIVERY_REASON", name + "dites pourquoi une partie est refusée.");
            if (onPaper.signum() == 0 && counted.signum() == 0) continue;
            BigDecimal accepted = counted.subtract(refused);
            Map<UUID, BigDecimal> shares = new LinkedHashMap<>();
            for (NewShare s : l.shares() == null ? List.<NewShare>of() : l.shares()) {
                if (s.quantity() == null || s.quantity().signum() == 0) continue;
                UUID place = place(me, d.projectId(), s.locationId(), s.partyId());
                if (!place.equals(main)) shares.merge(place, number(name, s.quantity()), BigDecimal::add);
            }
            if (shares.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add).compareTo(accepted) > 0) {
                throw new BusinessRuleException("BL_SHARED_TOO_MUCH", name + "vous partagez plus que ce qui est accepté.");
            }
            out.add(new Ready(l, onPaper, refused, accepted, reason, shares));
        }
        if (out.isEmpty()) throw new BadRequestException("LINES_REQUIRED", "Écrivez au moins un matériel arrivé.");
        return out;
    }

    private void said(AppUser me, UUID line, Ready l) {
        jdbc.update("update bon_livraison_line set on_paper = ?, refused = ?, refuse_reason = ? where id = ?", l.onPaper(), l.refused(), l.reason(), line);
        l.shares().forEach((place, quantity) -> jdbc.update("insert into bon_livraison_share (org_id, line_id, location_id, quantity) values (?, ?, ?, ?)", me.getOrgId(), line, place, quantity));
    }

    /** Written on the paper and not here, or all refused: nothing enters, but the line is kept, or the claim to the supplier would have no proof. */
    private void nothingAccepted(AppUser me, UUID bl, UUID order, Ready l) {
        NewLine a = l.asked();
        int written = jdbc.update("""
                insert into bon_livraison_line (org_id, bon_livraison_id, bc_line_id, item_id, qty_received, uom, on_paper, refused, refuse_reason, created_by)
                select i.org_id, ?, o.id, i.id, 0, coalesce(o.uom, i.uom), ?, ?, ?, ? from stock_item i
                  left join purchase_order_line o on o.id = ? and o.org_id = i.org_id and o.purchase_order_id = ? and o.item_id = i.id
                 where i.id = ? and i.org_id = ? and (?::uuid is null or o.id is not null)
                """, bl, l.onPaper(), l.refused(), l.reason(), me.getId(), a.bcLineId(), order, a.itemId(), me.getOrgId(), a.bcLineId());
        if (written == 0) throw new BusinessRuleException("BL_LINE_BC_MISMATCH", "La ligne ne référence pas une ligne du bon de commande lié");
    }

    private UUID place(AppUser me, UUID project, UUID location, UUID party) {
        if (party != null) return holders.place(me, project, party);
        if (location == null) return stores.only(me, project);
        return jdbc.queryForList("select id from stock_location where id = ? and org_id = ? and active and (type = 'CENTRAL' or project_id = ?)", UUID.class, location, me.getOrgId(), project)
                .stream().findFirst().orElseThrow(() -> new ResourceNotFoundException("LOCATION_NOT_FOUND", "Dépôt introuvable sur ce chantier."));
    }

    private static BigDecimal number(String name, BigDecimal q) {
        if (q.signum() < 0 || q.stripTrailingZeros().scale() > 3) throw new BadRequestException("BL_LINE_QTY_INVALID", name + "une quantité est positive, avec 3 chiffres après la virgule au plus.");
        return q;
    }

    private static String blank(String s, int max) {
        String t = s == null || s.isBlank() ? null : s.trim();
        if (t != null && t.length() > max) throw new BadRequestException("TEXT_TOO_LONG", max + " lettres au plus : « " + t.substring(0, 20) + "… »");
        return t;
    }
}
