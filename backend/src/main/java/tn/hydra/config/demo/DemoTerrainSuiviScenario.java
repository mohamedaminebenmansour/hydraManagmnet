package tn.hydra.config.demo;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import tn.hydra.place.LineWork;
import tn.hydra.place.SiteProblems;
import tn.hydra.place.SpecialPlaces;
import tn.hydra.subcontract.SubcontractAccess;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static tn.hydra.config.demo.DemoActs.as;

/** ROAD-7 (T266 to T271): on the line of « terrain », a jump, problems solved and one open, two difficult places. Runs after « terrain » (the names of the classes give the order). The chantier of road 6 stays as it was. Invented words and figures. */
@Component
@Profile("demo")
public class DemoTerrainSuiviScenario implements DemoScenario {

    private static final String BOSS = DemoScenarioRunner.GERANT_EMAIL, CHIEF = DemoTerrainScenario.CHIEF;

    /** hours: until it was solved. lost, cost: null when nobody knows. */
    private record Past(String kind, String text, int from, int to, int daysAgo, int hours, String solution, Integer lost, Integer cost) {}

    private static final List<Past> PAST = List.of(
            new Past("Eau dans la tranchée", "Infiltration sur un côté", 120, 130, 12, 5, "Rigole au fond et pompe", 4, null),
            new Past("Eau dans la tranchée", "Le fond est plein d'eau le matin", 300, 340, 9, 20, "Pompe la nuit et lit de gravier avant la pose", 18, 420),
            new Past("Eau dans la tranchée", "Encore de l'eau après la pluie", 360, 380, 5, 6, "Pompe mise la veille", 6, 90),
            new Past("Rocher", "Le godet ne passe plus", 440, 470, 4, 30, "Brise-roche loué une journée, lit de sable plus épais", 24, 980),
            new Past("Panne d'engin", "Pelle arrêtée, flexible percé", 500, 500, 3, 26, "Flexible changé par le mécanicien", 16, 260));

    private final JdbcTemplate jdbc;
    private final SubcontractAccess people;
    private final LineWork lines;
    private final SiteProblems problems;
    private final SpecialPlaces specials;

    public DemoTerrainSuiviScenario(JdbcTemplate jdbc, SubcontractAccess people, LineWork lines, SiteProblems problems, SpecialPlaces specials) {
        this.jdbc = jdbc;
        this.people = people;
        this.lines = lines;
        this.problems = problems;
        this.specials = specials;
    }

    @Override
    public String key() { return "terrain-suivi"; }

    @Override
    public void apply(DemoContext ctx) {
        List<UUID> found = jdbc.queryForList("select l.id from lin_line l where l.org_id = ? and l.project_id = ? and not exists (select 1 from lin_special s where s.line_id = l.id and s.org_id = l.org_id) order by l.id limit 1", UUID.class, ctx.orgId(), ctx.projectId());
        if (found.isEmpty()) return;
        UUID line = found.getFirst();
        Instant now = Instant.now();
        as(ctx, CHIEF, a -> lines.seen(a, people.me(a), line, new LineWork.Seen(UUID.randomUUID(), "Tranchée", n(720), n(780), ctx.today(), null, null, null, null, true, "Traversée à préparer", null), null));
        for (Past p : PAST) {
            UUID id = UUID.randomUUID();
            Instant when = now.minus(Duration.ofDays(p.daysAgo()));
            as(ctx, CHIEF, a -> problems.say(a, people.me(a), new SiteProblems.Say(id, ctx.projectId(), p.kind(), p.text(), line, "Tranchée", n(p.from()), n(p.to()), null, null, null, null, when, null, false)));
            as(ctx, CHIEF, a -> { problems.solve(a, people.me(a), id, new SiteProblems.Solve(p.solution(), when.plus(Duration.ofHours(p.hours())), n(p.lost()), n(p.cost()))); return null; });
        }
        as(ctx, CHIEF, a -> problems.say(a, people.me(a), new SiteProblems.Say(UUID.randomUUID(), ctx.projectId(), "Réseau existant trouvé", "Un câble que le plan ne montre pas", line, "Tranchée", n(655), n(660), null, null, null, null, now.minus(Duration.ofHours(5)), null, true)));
        as(ctx, BOSS, a -> {
            specials.plan(people.me(a), line, new SpecialPlaces.Write(UUID.randomUUID(), "Traversée de route", n(670), n(710), "Route de la zone, passage de camions", List.of("Autorisation", "Signalisation", "Plaques de passage")));
            specials.plan(people.me(a), line, new SpecialPlaces.Write(UUID.randomUUID(), "Raccordement", n(960), null, null, List.of("Niveaux relevés aux deux bouts", "Pièces de raccord")));
            return null;
        });
    }

    private static BigDecimal n(Integer value) { return value == null ? null : BigDecimal.valueOf(value); }
}
