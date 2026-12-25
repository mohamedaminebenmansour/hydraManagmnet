package tn.hydra.process.chain;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * « Qui décide d'une commande » (T163), for who configures the circuits.
 *   GET  /api/size-circuit           the three sizes, and what is in place
 *   GET  /api/size-circuit/people    who could ask on a chantier, for « Essayer »
 *   POST /api/size-circuit/effect    the orders of the last 30 days in this circuit; writes nothing
 *   POST /api/size-circuit/try       an invented request, with the real people; writes nothing
 *   PUT  /api/size-circuit           the choice; size null = the circuit of before
 */
@RestController
@RequestMapping("/api/size-circuit")
@PreAuthorize("hasAuthority('PERM_PROCESS_ADMIN')")
public class SizeCircuitController {

    private final SizeCircuits circuits;
    private final CircuitTry trying;

    public SizeCircuitController(SizeCircuits circuits, CircuitTry trying) {
        this.circuits = circuits;
        this.trying = trying;
    }

    @GetMapping
    public SizeCircuits.Page page(Authentication auth) { return circuits.page(auth); }

    @GetMapping("/people")
    public List<CircuitTry.Person> people(Authentication auth, @RequestParam UUID projectId) { return trying.people(auth, projectId); }

    @PostMapping("/effect")
    public SizeCircuits.Effect effect(Authentication auth, @RequestBody SizeCircuits.Choice choice) { return circuits.effect(auth, choice); }

    @PostMapping("/try")
    public CircuitTry.Answer play(Authentication auth, @RequestBody CircuitTry.Ask ask) { return trying.play(auth, ask); }

    @PutMapping
    public SizeCircuits.Page choose(Authentication auth, @RequestBody SizeCircuits.Choice choice) { return circuits.choose(auth, choice); }
}
