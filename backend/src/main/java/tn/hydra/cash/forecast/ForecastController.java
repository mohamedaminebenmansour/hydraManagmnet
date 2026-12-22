package tn.hydra.cash.forecast;

import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * T31 (docs/modules/cash/prevision-13-semaines.md §5): the 13-week forecast.
 *   GET    /api/cash/insight/forecast               weeks, lines, point bas, sentence
 *   GET    /api/cash/insight/forecast/export        Excel: weeks and lines
 *   POST   /api/cash/insight/forecast/try           the same forecast with other dates; nothing is stored (PV11)
 *   POST   /api/cash/insight/forecast/items         add a typed line
 *   PUT    /api/cash/insight/forecast/items/{id}    change it
 *   DELETE /api/cash/insight/forecast/items/{id}    remove it (archived)
 *   GET    /api/cash/insight/forecast/taxes         the tax calendar
 *   PUT    /api/cash/insight/forecast/taxes         replace it (empty list: back to the defaults)
 */
@RestController
@RequestMapping("/api/cash/insight/forecast")
public class ForecastController {

    private static final String READ = "hasAuthority('PERM_BANK_READ') and hasAuthority('PERM_CASH_READ')";
    private static final String WRITE = READ + " and hasAuthority('PERM_CASH_SUBMIT')";
    private static final MediaType XLSX = MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final ForecastQuery forecast;
    private final ForecastItems items;
    private final TaxCalendar taxes;

    public ForecastController(ForecastQuery forecast, ForecastItems items, TaxCalendar taxes) {
        this.forecast = forecast;
        this.items = items;
        this.taxes = taxes;
    }

    @GetMapping
    @PreAuthorize(READ)
    public ForecastQuery.Forecast read(Authentication auth) {
        return forecast.read(auth);
    }

    @GetMapping("/export")
    @PreAuthorize(READ)
    public ResponseEntity<byte[]> export(Authentication auth) {
        return ResponseEntity.ok().contentType(XLSX)
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename("prevision-13-semaines.xlsx").build().toString())
                .body(forecast.export(auth));
    }

    @PostMapping("/try")
    @PreAuthorize(READ)
    public ForecastTrial.Trial attempt(@RequestBody List<ForecastTrial.Move> moves, Authentication auth) {
        return forecast.attempt(auth, moves);
    }

    @PostMapping("/items")
    @PreAuthorize(WRITE)
    public ForecastItems.Item add(@RequestBody ForecastItems.ItemRequest body, Authentication auth) {
        return items.add(forecast.me(auth), body);
    }

    @PutMapping("/items/{id}")
    @PreAuthorize(WRITE)
    public ForecastItems.Item change(@PathVariable UUID id, @RequestBody ForecastItems.ItemRequest body, Authentication auth) {
        return items.change(forecast.me(auth), id, body);
    }

    @DeleteMapping("/items/{id}")
    @PreAuthorize(WRITE)
    public ResponseEntity<Void> remove(@PathVariable UUID id, @RequestParam Integer version, Authentication auth) {
        items.remove(forecast.me(auth), id, version);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/taxes")
    @PreAuthorize("hasAuthority('PERM_BANK_READ') or hasAuthority('PERM_ORG_SETTINGS')")
    public TaxCalendar.Calendar taxes(Authentication auth) {
        return taxes.read(forecast.me(auth).getOrgId());
    }

    @PutMapping("/taxes")
    @PreAuthorize("hasAuthority('PERM_ORG_SETTINGS')")
    public TaxCalendar.Calendar changeTaxes(@RequestBody List<TaxCalendar.Tax> body, Authentication auth) {
        return taxes.change(forecast.me(auth), body);
    }
}
