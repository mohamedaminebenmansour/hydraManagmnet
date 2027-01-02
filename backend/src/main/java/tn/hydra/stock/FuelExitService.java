package tn.hydra.stock;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** T444 (docs/modules/stock/gasoil-du-depot.md GD4 to GD6): the storekeeper answers for the litres of a day sheet: they leave the store now, they already left, or they never left it. */
@Service
public class FuelExitService {

    /** id: made by the screen, so sending twice is once. moveId: the exit already written by hand. another: the person saw that an exit exists and says this is a second one. */
    public record Answer(UUID id, UUID dayId, UUID partyId, BigDecimal expected, BigDecimal litres, UUID locationId, UUID itemId, UUID moveId, Boolean another, String reason) {}

    private final JdbcTemplate jdbc;
    private final FuelExitQuery query;
    private final StockExitService exits;
    private final EventLogService audit;

    public FuelExitService(JdbcTemplate jdbc, FuelExitQuery query, StockExitService exits, EventLogService audit) {
        this.jdbc = jdbc;
        this.query = query;
        this.exits = exits;
        this.audit = audit;
    }

    @Transactional
    public void answer(Authentication auth, AppUser me, Answer a) {
        if (a == null || a.id() == null || a.dayId() == null) throw new BadRequestException("FUEL_EXIT_INVALID", "Choisissez la fiche du jour.");
        jdbc.queryForList("select pg_advisory_xact_lock(hashtextextended(?, 444))", a.dayId().toString());       // two people, one sheet: one after the other
        if (!jdbc.queryForList("select 1 from fuel_exit where id = ? and org_id = ? and created_by = ?", a.id(), me.getOrgId(), me.getId()).isEmpty()) return;
        FuelExitQuery.Wait w = query.one(me, a.dayId(), a.partyId());
        if (a.expected() != null && a.expected().compareTo(w.litres()) != 0) throw new BusinessRuleException("FUEL_EXIT_CHANGED", "La fiche a changé depuis : elle dit maintenant " + StockExitService.number(w.litres()) + " litres. Relisez, puis confirmez.");
        String reason = StockExitService.blank(a.reason());
        if (reason != null) { nothingLeft(me, a, w, reason); return; }
        write(me, a, w, a.moveId() == null ? takeOut(auth, me, a, w) : known(me, a, w), null);
        audit.log("FUEL_EXIT_CONFIRMED", "site_day", w.dayId(), "{\"litres\":" + w.litres().toPlainString() + ",\"linked\":" + (a.moveId() != null) + "}");
    }

    private void nothingLeft(AppUser me, Answer a, FuelExitQuery.Wait w, String reason) {
        if (reason.length() < 3 || reason.length() > 300) throw new BadRequestException("FUEL_EXIT_REASON", "Dites pourquoi, en 3 à 300 lettres.");
        write(me, a, w, null, reason);
        audit.log("FUEL_EXIT_REFUSED", "site_day", w.dayId(), "{\"litres\":" + w.litres().toPlainString() + "}");
    }

    private UUID takeOut(Authentication auth, AppUser me, Answer a, FuelExitQuery.Wait w) {
        List<FuelExitQuery.Already> already = query.already(me, w);
        if (!already.isEmpty() && !Boolean.TRUE.equals(a.another())) {
            throw new BusinessRuleException("FUEL_ALREADY_OUT", "Ce jour, " + StockExitService.number(already.getFirst().litres()) + " litres sont déjà sortis pour ce chantier. Dites si c'est le même gasoil, pour ne pas le compter deux fois.");
        }
        if (a.itemId() == null || a.locationId() == null) throw new BadRequestException("FUEL_EXIT_STORE", "Choisissez le dépôt.");
        if (jdbc.queryForList("select 1 from stock_item i where i.id = ? and i.org_id = ? and " + FuelExitQuery.FUEL, a.itemId(), me.getOrgId()).isEmpty()) throw new BadRequestException("FUEL_EXIT_ITEM", "Ce matériel n'est pas un carburant en litres.");
        UUID exit = UUID.randomUUID();
        exits.post(auth, new StockExitService.NewExit(exit, "WORK", a.locationId(), w.projectId(), w.day(), List.of(new StockExitService.NewLine(a.itemId(), a.litres() == null ? w.litres() : a.litres())),
                null, true, w.partyId(), "Engins du chantier", null, "Gasoil de la fiche du jour : " + cut(w.machines())), List.of());
        List<UUID> moves = jdbc.queryForList("select x.move_id from stock_exit_line x join stock_exit e on e.id = x.exit_id where x.exit_id = ? and e.project_id = ?", UUID.class, exit, w.projectId());
        if (moves.isEmpty()) throw new BadRequestException("FUEL_EXIT_STORE", "Ce dépôt est celui d'un autre chantier.");
        return moves.getFirst();
    }

    private UUID known(AppUser me, Answer a, FuelExitQuery.Wait w) {
        if (query.already(me, w).stream().noneMatch(x -> x.moveId().equals(a.moveId()))) throw new BusinessRuleException("FUEL_EXIT_MOVE", "Cette sortie ne peut pas être celle de la fiche. Rouvrez, puis recommencez.");
        return a.moveId();
    }

    private void write(AppUser me, Answer a, FuelExitQuery.Wait w, UUID move, String reason) {
        jdbc.update("insert into fuel_exit (id, org_id, project_id, day_id, party_id, litres, stock_move_id, reason, created_by) values (?, ?, ?, ?, ?, ?, ?, ?, ?)",
                a.id(), me.getOrgId(), w.projectId(), w.dayId(), w.partyId(), w.litres(), move, reason, me.getId());
    }

    private static String cut(String s) { return s.length() > 400 ? s.substring(0, 400) + "…" : s; }
}
