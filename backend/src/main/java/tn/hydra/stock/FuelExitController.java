package tn.hydra.stock;

import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * T444: the fuel of the day sheets taken from our store.
 *   GET  /api/stock/fuel-exits                       what waits for the storekeeper
 *   GET  /api/stock/fuel-exits/start?dayId&partyId   one of them: the stores that have fuel, the exits already written that day
 *   POST /api/stock/fuel-exits                       it leaves now, it already left, or it never left
 */
@RestController
@RequestMapping("/api/stock/fuel-exits")
@PreAuthorize("hasAuthority('PERM_STOCK_MOVE')")
public class FuelExitController {

    private final StockExitQuery people;
    private final FuelExitQuery query;
    private final FuelExitService service;

    public FuelExitController(StockExitQuery people, FuelExitQuery query, FuelExitService service) {
        this.people = people;
        this.query = query;
        this.service = service;
    }

    @GetMapping
    public List<FuelExitQuery.Wait> waiting(Authentication auth) { return query.waiting(people.me(auth)); }

    @GetMapping("/start")
    public FuelExitQuery.Start start(@RequestParam UUID dayId, @RequestParam(required = false) UUID partyId, Authentication auth) { return query.start(people.me(auth), dayId, partyId); }

    @PostMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void answer(@RequestBody FuelExitService.Answer body, Authentication auth) { service.answer(auth, people.me(auth), body); }
}
