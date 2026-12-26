package tn.hydra.timeline;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import tn.hydra.cash.CashService;
import tn.hydra.cash.PartyService;
import tn.hydra.cash.batch.BatchQuery;
import tn.hydra.document.service.DocumentService;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.field.SiteDayQuery;
import tn.hydra.field.SiteEntryQuery;
import tn.hydra.letter.LetterQuery;
import tn.hydra.letter.dated.DatedPapers;
import tn.hydra.market.MarketAccess;
import tn.hydra.market.delay.StopQuery;
import tn.hydra.market.extra.ExtraQuery;
import tn.hydra.quality.site.SiteTestQuery;
import tn.hydra.project.ProjectService;
import tn.hydra.purchase.BonLivraisonService;
import tn.hydra.purchase.FactureService;
import tn.hydra.purchase.PurchaseOrderService;
import tn.hydra.subcontract.SubcontractAccess;
import tn.hydra.ticket.TicketService;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.util.UUID;

/**
 * T83 (HI1): may this person read this record? The question goes to the module of the record, the same read as its page, so the history can
 * never open wider than the page. Refused: 403 without the right, 404 when the record is not theirs to see.
 */
@Component("recordGate")
public class RecordGate {

    private final JdbcTemplate jdbc;
    private final AppUserRepository users;
    private final ProjectService projects;
    private final TicketService tickets;
    private final DocumentService documents;
    private final PurchaseOrderService orders;
    private final BonLivraisonService receipts;
    private final FactureService invoices;
    private final CashService cash;
    private final PartyService parties;
    private final BatchQuery batches;
    private final SubcontractAccess contracts;
    private final MarketAccess markets;
    private final StopQuery stops;
    private final ExtraQuery extras;
    private final SiteTestQuery siteTests;
    private final LetterQuery letters;
    private final DatedPapers papers;
    private final SiteEntryQuery entries;
    private final SiteDayQuery days;

    RecordGate(JdbcTemplate jdbc, AppUserRepository users, ProjectService projects, TicketService tickets, DocumentService documents,
               PurchaseOrderService orders, BonLivraisonService receipts, FactureService invoices, CashService cash, PartyService parties,
               BatchQuery batches, SubcontractAccess contracts, MarketAccess markets, StopQuery stops, ExtraQuery extras, SiteTestQuery siteTests, LetterQuery letters, SiteEntryQuery entries,
               SiteDayQuery days, DatedPapers papers) {
        this.papers = papers;
        this.jdbc = jdbc;
        this.users = users;
        this.projects = projects;
        this.tickets = tickets;
        this.documents = documents;
        this.orders = orders;
        this.receipts = receipts;
        this.invoices = invoices;
        this.cash = cash;
        this.parties = parties;
        this.batches = batches;
        this.contracts = contracts;
        this.markets = markets;
        this.stops = stops;
        this.extras = extras;
        this.siteTests = siteTests;
        this.letters = letters;
        this.entries = entries;
        this.days = days;
    }

    /** The right of the page (one of them is enough). */
    public boolean mayOpen(Authentication auth, RecordKind kind) {
        return RecordReader.of(null, auth).hasOne(kind.permissions());
    }

    /** This record, seen by this person, else 404. Gives back who reads. */
    RecordReader open(Authentication auth, RecordKind kind, UUID id) {
        AppUser me = users.findByEmail(auth.getName()).orElseThrow();
        if (id == null && kind != RecordKind.COMPANY) throw missing();
        boolean seen = switch (kind) {
            case PROJECT -> projects.get(auth, id) != null;
            case TICKET -> tickets.get(auth, id) != null;
            case DOCUMENT -> documents.get(auth, id) != null;
            case ORDER -> { orders.requireReadable(auth, id); yield true; }
            case RECEIPT -> receipts.detail(auth, id) != null;
            case INVOICE -> invoices.detail(auth, id) != null;
            case OPERATION -> cash.getMovement(auth, id) != null;
            case PARTY -> parties.get(auth, id) != null;
            case BATCH -> batches.detail(auth, id) != null;
            case CONTRACT -> contracts.header(me, id, SubcontractAccess.READ) != null;
            case MARKET -> markets.header(me, id, MarketAccess.READ) != null;
            case STOP -> stops.one(me, id) != null;
            case EXTRA -> extras.one(me, id) != null;
            case SITE_TEST -> siteTests.one(me, id) != null;
            case DATED_PAPER -> papers.one(me, id) != null;
            case LETTER -> letters.one(me, id) != null;
            case SITE_ENTRY -> entries.detail(me, id) != null;
            case SITE_REQUEST -> exists("select 1 from site_request t where t.id = ? and t.org_id = ? and hydra_sees_request(t.id, ?)", id, me.getOrgId(), me.getId());
            case SITE_MESSAGE -> exists("select 1 from site_message t where t.id = ? and t.org_id = ? and hydra_sees_message(t.id, ?)", id, me.getOrgId(), me.getId());
            case SITE_DAY -> days.sheet(me, id) != null;
            case SITE_TEAM -> exists("select 1 from site_team t where t.id = ? and t.org_id = ? and hydra_sees_project(t.project_id, ?, 'SITE_DAY_READ')", id, me.getOrgId(), me.getId());
            // Its breakdowns are in the history: all of them must be on chantiers this person sees.
            case MACHINE -> exists("select 1 from site_resource t where t.id = ? and t.org_id = ? and t.kind = 'MACHINE' and not exists (select 1 from machine_breakdown b where b.resource_id = t.id and not hydra_sees_project(b.project_id, ?, 'MACHINE_READ'))",
                    id, me.getOrgId(), me.getId());
            case BOX -> exists("select 1 from cash_pot t where t.id = ? and t.org_id = ? and hydra_sees_pot(t.id, ?)", id, me.getOrgId(), me.getId());
            case ITEM -> exists("select 1 from stock_item t where t.id = ? and t.org_id = ?", id, me.getOrgId());
            case ITEM_FAMILY -> exists("select 1 from item_family t where t.id = ? and t.org_id = ?", id, me.getOrgId());
            case USER -> exists("select 1 from app_user t where t.id = ? and t.org_id = ?", id, me.getOrgId());
            case ROLE -> exists("select 1 from role t where t.id = ? and (t.org_id = ? or t.org_id is null)", id, me.getOrgId());
            case CERTIFICATE -> exists("select 1 from withholding_certificate t where t.id = ? and t.org_id = ?", id, me.getOrgId());
            case COMPANY -> true;
        };
        if (!seen) throw missing();
        return RecordReader.of(me.getOrgId(), auth);
    }

    private boolean exists(String sql, Object... args) {
        return Boolean.TRUE.equals(jdbc.queryForObject("select exists (" + sql + ")", Boolean.class, args));
    }

    private static ResourceNotFoundException missing() {
        return new ResourceNotFoundException("RECORD_NOT_FOUND", "Fiche introuvable, ou vous ne la voyez pas.");
    }
}
