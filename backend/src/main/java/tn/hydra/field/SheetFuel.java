package tn.hydra.field;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.audit.EventLogService;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.document.domain.DocType;
import tn.hydra.document.service.DownloadFile;
import tn.hydra.document.service.PaperFiles;
import tn.hydra.user.AppUser;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/** T444 (docs/modules/stock/gasoil-du-depot.md GD1, GD2, GD7): where the litres of a sheet come from, asked once for a sheet, and the ticket of the station. */
@Component
public class SheetFuel {

    /** from: STORE, STATION, null = not said. toConfirm: litres the storekeeper did not answer for yet. tickets: documents. */
    public record Said(String from, BigDecimal toConfirm, List<UUID> tickets) {}

    static final int MAX_TICKETS = 3;

    private final JdbcTemplate jdbc;
    private final PaperFiles papers;
    private final EventLogService audit;

    public SheetFuel(JdbcTemplate jdbc, PaperFiles papers, EventLogService audit) {
        this.jdbc = jdbc;
        this.papers = papers;
        this.audit = audit;
    }

    Said of(UUID org, UUID day) {
        String from = jdbc.queryForObject("select fuel_from from site_day where id = ? and org_id = ?", String.class, day, org);
        if (from == null) return new Said(null, null, List.of());
        return new Said(from, jdbc.queryForObject("select sum(litres) from fuel_to_give where org_id = ? and day_id = ?", BigDecimal.class, org, day),
                jdbc.queryForList("select document_id from fuel_paper where org_id = ? and day_id = ? order by created_at", UUID.class, org, day));
    }

    /** The last answer of this chantier: proposed, never written alone. */
    String last(UUID org, UUID project) {
        return jdbc.queryForList("select fuel_from from site_day where org_id = ? and project_id = ? and fuel_from is not null order by day desc, created_at desc limit 1", String.class, org, project)
                .stream().findFirst().orElse(null);
    }

    /** Null = this sender does not ask (the phone): what is written stays. Without litres there is nothing to say. Gives the sentence for the person, or null. */
    String write(AppUser me, UUID day, String from) {
        if (from != null && !"STORE".equals(from) && !"STATION".equals(from)) throw new BadRequestException("FUEL_FROM", "Dites d'où vient le gasoil : de notre dépôt, ou d'une station.");
        BigDecimal litres = jdbc.queryForObject("select sum(fuel_litres) from site_day_line where org_id = ? and day_id = ?", BigDecimal.class, me.getOrgId(), day);
        if (litres == null) jdbc.update("update site_day set fuel_from = null where id = ? and org_id = ? and fuel_from is not null", day, me.getOrgId());
        else if (from != null) jdbc.update("update site_day set fuel_from = ? where id = ? and org_id = ? and fuel_from is distinct from ?", from, day, me.getOrgId(), from);
        if (litres == null || !"STORE".equals(from)) return null;
        BigDecimal left = of(me.getOrgId(), day).toConfirm();
        return left == null ? null : "Gasoil : " + SiteDayService.number(left) + " litres à sortir du dépôt. Le magasinier confirme.";
    }

    @Transactional
    public void ticket(Authentication auth, AppUser me, SiteDayQuery.Row day, MultipartFile file) {
        if (!day.canChange()) throw new AccessDeniedException("Sheet not changeable by this person");
        Said said = of(me.getOrgId(), day.id());
        if (!"STATION".equals(said.from())) throw new BadRequestException("FUEL_TICKET", "Un ticket se joint quand le gasoil vient d'une station.");
        if (said.tickets().size() >= MAX_TICKETS) throw new BadRequestException("FUEL_TICKET_MANY", MAX_TICKETS + " tickets au maximum pour une fiche.");
        UUID doc = papers.keep(auth, day.projectId(), "03_EXEC.PHOTOS", "Ticket de gasoil", DocType.PHOTO, file);
        jdbc.update("insert into fuel_paper (document_id, org_id, day_id, created_by) values (?, ?, ?, ?)", doc, me.getOrgId(), day.id(), me.getId());
        audit.log("FUEL_TICKET_ADDED", "site_day", day.id(), "{}");
    }

    public DownloadFile open(AppUser me, UUID document) {
        if (jdbc.queryForList("select 1 from fuel_paper f join site_day d on d.id = f.day_id where f.document_id = ? and f.org_id = ? and hydra_sees_project(d.project_id, ?, 'SITE_DAY_READ')",
                document, me.getOrgId(), me.getId()).isEmpty()) throw new ResourceNotFoundException("FUEL_TICKET_NOT_FOUND", "Ticket introuvable.");
        return papers.open(me.getOrgId(), document);
    }
}
