package tn.hydra.field.report;

import org.springframework.core.io.Resource;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.field.ReportPeriod;
import tn.hydra.field.SiteDayStory;
import tn.hydra.field.SiteMonth;
import tn.hydra.place.EntryPlaces;
import tn.hydra.user.AppUser;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

/** T376 (docs/modules/field/rapport-du-mois.md RM9 to RM13): the report of a day or of a month, as a page, a PDF or an Excel. One reading, {@link SiteMonth}, for the three: they cannot say different things. */
@Service
public class SiteReport {

    private final SiteMonth months;
    private final EntryPlaces places;
    private final SiteDayStory story;

    public SiteReport(SiteMonth months, EntryPlaces places, SiteDayStory story) {
        this.months = months;
        this.places = places;
        this.story = story;
    }

    @Transactional(readOnly = true)
    public SiteMonth.Page read(Authentication auth, AppUser me, UUID projectId, ReportPeriod period) {
        SiteMonth.Page page = months.read(auth, me, projectId, period);
        List<UUID> entries = Stream.concat(page.pieces().stream(), page.waits().stream()).map(SiteMonth.Piece::entryId).toList();
        Map<UUID, String> words = new HashMap<>();
        places.of(me, projectId, entries).forEach((entry, where) -> words.put(entry, where.words()));
        return page.placed(words);
    }

    @Transactional(readOnly = true)
    public byte[] pdf(Authentication auth, AppUser me, UUID projectId, ReportPeriod period) {
        return SiteReportPdf.write(read(auth, me, projectId, period), period, ReportColumn.USUAL, url -> photo(me, url));
    }

    @Transactional(readOnly = true)
    public byte[] excel(Authentication auth, AppUser me, UUID projectId, ReportPeriod period) {
        return SiteReportExcel.write(read(auth, me, projectId, period), period, ReportColumn.USUAL);
    }

    /** With the rule of the page of the day: a photo this person may not open is not in their PDF. */
    private Resource photo(AppUser me, String url) { return story.photo(me, UUID.fromString(url.substring(url.lastIndexOf('/') + 1))).resource(); }
}
