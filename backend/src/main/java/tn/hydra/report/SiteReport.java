package tn.hydra.report;

import com.fasterxml.jackson.annotation.JsonUnwrapped;
import org.springframework.core.io.Resource;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.field.ReportPeriod;
import tn.hydra.field.SheetDays;
import tn.hydra.field.SiteDayStory;
import tn.hydra.field.SiteMonth;
import tn.hydra.place.EntryPlaces;
import tn.hydra.user.AppUser;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/** T376, T377 (docs/modules/field/rapport-du-mois.md RM9 to RM17): the report of a day, of a week or of a month, as a page, a PDF or an Excel. One reading, {@link SiteMonth}, for the three: they cannot say different things. */
@Service
public class SiteReport {

    /** said: day by day, with the rain and the breakdowns. columns: of « Travaux faits », in the order of the company. */
    public record Report(@JsonUnwrapped SiteMonth.Page page, SheetDays.Said said, List<ReportColumns.Shown> columns) {}

    private final SheetDays sheets;
    private final ReportColumns columns;
    private final SiteMonth months;
    private final EntryPlaces places;
    private final SiteDayStory story;

    public SiteReport(SiteMonth months, SheetDays sheets, ReportColumns columns, EntryPlaces places, SiteDayStory story) {
        this.sheets = sheets;
        this.columns = columns;
        this.months = months;
        this.places = places;
        this.story = story;
    }

    @Transactional(readOnly = true)
    public Report read(Authentication auth, AppUser me, UUID projectId, ReportPeriod period) {
        SiteMonth.Page page = months.read(auth, me, projectId, period);
        List<UUID> entries = Stream.concat(page.pieces().stream(), page.waits().stream()).map(SiteMonth.Piece::entryId).toList();
        Map<UUID, String> words = new HashMap<>();
        places.of(me, projectId, entries).forEach((entry, where) -> words.put(entry, where.words()));
        return new Report(page.placed(words), sheets.of(me, projectId, period), columns.shown(me.getOrgId(), period));
    }

    @Transactional(readOnly = true)
    public byte[] pdf(Authentication auth, AppUser me, UUID projectId, ReportPeriod period) {
        return SiteReportPdf.write(read(auth, me, projectId, period), period, url -> photo(me, url));
    }

    @Transactional(readOnly = true)
    public byte[] excel(Authentication auth, AppUser me, UUID projectId, ReportPeriod period) {
        return SiteReportExcel.write(read(auth, me, projectId, period), period);
    }

    /** With the rule of the page of the day: a photo this person may not open is not in their PDF. */
    private Resource photo(AppUser me, String url) { return story.photo(me, UUID.fromString(url.substring(url.lastIndexOf('/') + 1))).resource(); }
}
