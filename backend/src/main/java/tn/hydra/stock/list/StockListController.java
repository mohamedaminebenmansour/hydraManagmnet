package tn.hydra.stock.list;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.UUID;

/**
 * T209 (docs/modules/stock/README.md): the lists of « Stock ». All need STOCK_VIEW, on the stores the person sees.
 *   GET /api/stock/lists/stock, /stock/export     what is in the stores
 *   GET /api/stock/lists/moves, /moves/export     what moved
 */
@RestController
@RequestMapping("/api/stock/lists")
@PreAuthorize("hasAuthority('PERM_STOCK_VIEW')")
public class StockListController {

    private final StockListQuery query;

    public StockListController(StockListQuery query) { this.query = query; }

    @GetMapping("/stock")
    public StockListQuery.StockPage stock(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) UUID locationId, @RequestParam(required = false) String level,
                                          @RequestParam(required = false) String q, @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return query.stock(query.me(auth), new StockListQuery.StockFilter(projectId, locationId, level, q), page, size);
    }

    @GetMapping("/stock/export")
    public ResponseEntity<byte[]> stockExcel(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) UUID locationId, @RequestParam(required = false) String level,
                                             @RequestParam(required = false) String q, Authentication auth) {
        return excel("stock.xlsx", query.stockExcel(query.me(auth), new StockListQuery.StockFilter(projectId, locationId, level, q)));
    }

    @GetMapping("/moves")
    public StockListQuery.MoveList moves(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) UUID locationId, @RequestParam(required = false) UUID itemId,
                                         @RequestParam(required = false) String kind, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                         @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String q,
                                         @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return query.moves(query.me(auth), new StockListQuery.MoveFilter(projectId, locationId, itemId, kind, from, to, q), page, size);
    }

    @GetMapping("/moves/export")
    public ResponseEntity<byte[]> movesExcel(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) UUID locationId, @RequestParam(required = false) UUID itemId,
                                             @RequestParam(required = false) String kind, @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                             @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to, @RequestParam(required = false) String q, Authentication auth) {
        return excel("mouvements-de-stock.xlsx", query.movesExcel(query.me(auth), new StockListQuery.MoveFilter(projectId, locationId, itemId, kind, from, to, q)));
    }

    @GetMapping("/places")
    public StockListQuery.PlacePage places(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) String state, @RequestParam(required = false) String q,
                                           @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size, Authentication auth) {
        return query.places(query.me(auth), new StockListQuery.PlaceFilter(projectId, state, q), page, size);
    }

    @GetMapping("/places/export")
    public ResponseEntity<byte[]> placesExcel(@RequestParam(required = false) UUID projectId, @RequestParam(required = false) String state, @RequestParam(required = false) String q, Authentication auth) {
        return excel("emplacements.xlsx", query.placesExcel(query.me(auth), new StockListQuery.PlaceFilter(projectId, state, q)));
    }

    private static ResponseEntity<byte[]> excel(String name, byte[] body) {
        return ResponseEntity.ok().header("Content-Disposition", "attachment; filename=\"" + name + "\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")).body(body);
    }
}
