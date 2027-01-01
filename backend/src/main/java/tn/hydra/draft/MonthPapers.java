package tn.hydra.draft;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.common.DraftPaper;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.market.MarketDraft;
import tn.hydra.subcontract.ContractDraft;
import tn.hydra.user.AppUser;

import java.sql.Date;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** T380 (docs/modules/market/papiers-du-mois.md): the papers of the month of a chantier, prepared from what was accepted there. Each contract keeps its own rules and its own rights. */
@Service
public class MonthPapers {

    static final ZoneId TUNIS = ZoneId.of("Africa/Tunis");

    public record Site(UUID id, String name) {}

    /** sites: the chantiers where this person writes papers; projectId: the one read, null when there is none. toVerify: the work said by the chantier until this day, that nobody accepted or refused. refused: what was asked and not prepared, with the reason (only after an action). */
    public record Page(List<Site> sites, UUID projectId, LocalDate end, LocalDate today, int toVerify, List<DraftPaper> papers, List<Refused> refused) {}

    public record Refused(UUID id, String why) {}

    public record Asked(UUID projectId, LocalDate end, List<UUID> ids) {}

    private final JdbcTemplate jdbc;
    private final MarketDraft markets;
    private final ContractDraft contracts;

    public MonthPapers(JdbcTemplate jdbc, MarketDraft markets, ContractDraft contracts) {
        this.jdbc = jdbc;
        this.markets = markets;
        this.contracts = contracts;
    }

    public Page page(AppUser me, UUID site, LocalDate asked) { return page(me, site, asked, List.of()); }

    private Page page(AppUser me, UUID site, LocalDate asked, List<Refused> refused) {
        LocalDate end = end(asked);
        List<Site> sites = sites(me);
        if (site == null && sites.isEmpty()) return new Page(sites, null, end, LocalDate.now(TUNIS), 0, List.of(), refused);
        UUID at = site == null ? sites.getFirst().id() : site;
        known(sites, at);
        List<UUID> his = contracts.mine(me, at), client = markets.mine(me, at);
        List<DraftPaper> out = new ArrayList<>();
        his.forEach(c -> out.add(contracts.of(me, c, end)));
        client.forEach(m -> out.add(markets.of(me, m, end)));
        return new Page(sites, at, end, LocalDate.now(TUNIS), toVerify(jdbc, me, at, end), out, refused);
    }

    /** The work said by the chantier until this day, that nobody accepted or refused. */
    static int toVerify(JdbcTemplate jdbc, AppUser me, UUID at, LocalDate end) {
        Integer waits = jdbc.queryForObject("select count(*) from site_entry where org_id = ? and project_id = ? and kind = 'WORK' and status = 'PENDING' and not exists (select 1 from lin_rock_mark k where k.entry_id = site_entry.id) and (captured_at at time zone 'Africa/Tunis')::date <= ?", Integer.class, me.getOrgId(), at, Date.valueOf(end));
        return waits == null ? 0 : waits;
    }

    /** PM5: each draft alone: one that is refused does not stop the others. */
    public Page prepare(AppUser me, Asked a) {
        if (a == null || a.projectId() == null || a.ids() == null || a.ids().isEmpty() || a.ids().size() > 200) throw new BadRequestException("MONTH_PAPERS", "Choisissez au moins un papier.");
        LocalDate end = end(a.end());
        known(sites(me), a.projectId());
        List<UUID> his = contracts.mine(me, a.projectId()), client = markets.mine(me, a.projectId());
        if (a.ids().stream().anyMatch(i -> !his.contains(i) && !client.contains(i))) throw new ResourceNotFoundException("CONTRACT_NOT_FOUND", "Contrat introuvable sur ce chantier.");
        List<Refused> refused = new ArrayList<>();
        for (UUID id : a.ids().stream().distinct().toList()) {
            try {
                if (his.contains(id)) contracts.prepare(me, id, end); else markets.prepare(me, id, end);
            } catch (BusinessRuleException | BadRequestException e) {
                refused.add(new Refused(id, e.getMessage()));
            }
        }
        return page(me, a.projectId(), end, refused);
    }

    private List<Site> sites(AppUser me) {
        return jdbc.query("select id, name from project where org_id = ? and status = 'ACTIF' and (hydra_sees_project(id, ?, 'SUBCONTRACT_WRITE') or hydra_sees_project(id, ?, 'MARKET_WRITE')) order by name",
                (rs, n) -> new Site(rs.getObject(1, UUID.class), rs.getString(2)), me.getOrgId(), me.getId(), me.getId());
    }

    private static void known(List<Site> mine, UUID site) {
        if (mine.stream().noneMatch(s -> s.id().equals(site))) throw new ResourceNotFoundException("PROJECT_NOT_FOUND", "Chantier introuvable.");
    }

    /** PM1: the month before until the 10th, then today. */
    static LocalDate end(LocalDate asked) {
        LocalDate today = LocalDate.now(TUNIS);
        if (asked == null) return today.getDayOfMonth() <= 10 ? today.withDayOfMonth(1).minusDays(1) : today;
        if (asked.isAfter(today) || asked.getYear() < 2000) throw new BadRequestException("MONTH_PAPERS_DAY", "Ce jour n'est pas encore arrivé.");
        return asked;
    }
}
