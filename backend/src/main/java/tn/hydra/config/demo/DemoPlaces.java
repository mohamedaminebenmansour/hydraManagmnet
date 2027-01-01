package tn.hydra.config.demo;

import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;
import tn.hydra.config.demo.DemoScenario.DemoContext;
import tn.hydra.field.SiteEntryFiles;
import tn.hydra.field.SiteEntryIntake;
import tn.hydra.field.SiteEntryService.NewEntry;
import tn.hydra.place.Grounds;
import tn.hydra.place.LineWork;
import tn.hydra.place.PieceModel;
import tn.hydra.place.Pieces;
import tn.hydra.place.SiteMap;
import tn.hydra.project.OuvrageService;
import tn.hydra.subcontract.SubcontractAccess;
import tn.hydra.ticket.TicketPlaces;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static tn.hydra.config.demo.DemoActs.as;
import static tn.hydra.config.demo.DemoActs.n;

/** ROAD-6: a line half laid, photos with their place, a message on the map and a reservoir in its pieces, for the demo chantier. Called by {@link DemoTerrainScenario}, through the real services. */
@Component
@Profile("demo")
class DemoPlaces {

    /** Said with the trench, never typed: earth, except one passage in rock where sand was put (T369). */
    private static final List<Grounds.Ground> GROUND = List.of(new Grounds.Ground("EARTH", n("0"), n("660")), new Grounds.Ground("ROCK", n("240"), n("300")), new Grounds.Ground("SAND", n("240"), n("300")));

    private static final String CHIEF = DemoTerrainScenario.CHIEF, BOSS = DemoScenarioRunner.GERANT_EMAIL;
    /** An invented alignment near no real work: a point every 60 m, going north-east. */
    private static final double LAT = 36.7000, LNG = 9.9000, NORTH = 0.00036, EAST = 0.00051;

    private final JdbcTemplate jdbc;
    private final SubcontractAccess people;
    private final LineWork lines;
    private final Pieces pieces;
    private final SiteMap map;
    private final TicketPlaces tickets;
    private final OuvrageService structures;
    private final SiteEntryIntake entries;
    private final SiteEntryFiles files;

    DemoPlaces(JdbcTemplate jdbc, SubcontractAccess people, LineWork lines, Pieces pieces, SiteMap map, TicketPlaces tickets, OuvrageService structures, SiteEntryIntake entries, SiteEntryFiles files) {
        this.jdbc = jdbc;
        this.people = people;
        this.lines = lines;
        this.pieces = pieces;
        this.map = map;
        this.tickets = tickets;
        this.structures = structures;
        this.entries = entries;
        this.files = files;
    }

    void seed(DemoContext ctx, UUID article) {
        UUID line = UUID.randomUUID();
        as(ctx, BOSS, a -> {
            map.place(people.me(a), ctx.projectId(), new SiteMap.Position(at(LAT, 0), at(LNG, 0)));
            StringBuilder points = new StringBuilder();
            for (int i = 0; i <= 16; i++) points.append("P").append(i + 1).append('\t').append(i * 60).append('\t').append(at(LAT, i * NORTH)).append('\t').append(at(LNG, i * EAST)).append('\n');
            lines.save(people.me(a), new LineWork.Write(line, ctx.projectId(), "T1, conduite principale", points.toString(), null));
            return null;
        });
        String[][] seen = {{"Tranchée", "2", "0", "540"}, {"Tranchée", "0", "540", "660"}, {"Pose", "1", "0", "420"}, {"Pose", "0", "420", "510"}, {"Essai", "1", "0", "240"}, {"Remblai", "1", "0", "180"}};
        for (String[] s : seen) {
            as(ctx, CHIEF, a -> lines.seen(a, people.me(a), line, new LineWork.Seen(UUID.randomUUID(), s[0], n(s[2]), n(s[3]), ctx.today().minusDays(Long.parseLong(s[1])), null, null, null, null, true, hides(s[0]) ? "Le client a déjà vu ce rocher" : null, GROUND), photo(s[0])));
        }
        as(ctx, CHIEF, a -> lines.measure(a, people.me(a), line, new LineWork.Measure(UUID.randomUUID(), "Pose", n("0"), n("240"), article, n("238.5"), "Mesuré au ruban, avec le chef d'équipe")));
        for (int[] p : new int[][] {{2, 9}, {5, 4}, {8, 1}, {8, 0}}) taken(ctx, p[0], p[1]);
        as(ctx, BOSS, a -> tickets.leave(a, people.me(a), new TicketPlaces.NewSpot(UUID.randomUUID(), ctx.projectId(), at(LAT, 6.4 * NORTH), at(LNG, 6.4 * EAST), "Reprendre la clôture avant la route", ctx.userId(CHIEF), true, false, null)));
        reservoir(ctx);
    }

    /** T400: the pipe goes over the rock of the trench, so a reason is asked. */
    private static boolean hides(String step) { return step.equals("Pose") || step.equals("Remblai"); }

    /** A photo that came from a phone, with its position, some days ago. */
    private void taken(DemoContext ctx, int point, int days) {
        as(ctx, CHIEF, a -> {
            UUID entry = UUID.randomUUID();
            Instant when = Instant.now().minus(Duration.ofDays(days)).minusSeconds(60);
            entries.receive(a, new NewEntry(entry, ctx.projectId(), "WORK", when, null, "Pose de conduite", null, null, null, null, null, null, null),
                    new SiteEntryIntake.FromPhone(null, 0, at(LAT, point * NORTH + 0.00002), at(LNG, point * EAST), n("9"), when, false, 1, null));
            files.receive(a, entry, UUID.randomUUID(), false, photo("Pose"));
            return null;
        });
    }

    private void reservoir(DemoContext ctx) {
        UUID plan = UUID.randomUUID();
        List<Pieces.WritePiece> all = new ArrayList<>();
        for (PieceModel.Piece p : PieceModel.cut(new PieceModel.Ask("ROUND", 10d, null, 4d, 0.3, 0.4, 0.2, 6, 2, 110d))) all.add(new Pieces.WritePiece(UUID.randomUUID(), p.label(), p.kind(), p.level(), p.steelKg(), p.formM2(), p.concreteM3()));
        as(ctx, BOSS, a -> {
            UUID ouvrage = jdbc.queryForList("select id from ouvrage where project_id = ? and org_id = ? and type = 'RESERVOIR' limit 1", UUID.class, ctx.projectId(), ctx.orgId()).stream().findFirst()
                    .orElseGet(() -> structures.create(a, ctx.projectId(), new OuvrageService.CreateOuvrageRequest("RESERVOIR", "RES-D1", "Réservoir 300 m³ (démo)", Map.of(), null)).id());
            pieces.save(people.me(a), new Pieces.Write(plan, ouvrage, "ROUND", null, all));
            return null;
        });
        for (int i = 0; i < 5; i++) {
            String[] steps = i < 3 ? new String[] {"STEEL", "FORM", "POUR"} : i == 3 ? new String[] {"STEEL", "FORM"} : new String[] {"STEEL"};
            UUID piece = all.get(i).id();
            for (String step : steps) {
                long before = i == 0 ? 6 : i < 3 ? 2 : 0;
                as(ctx, CHIEF, a -> { pieces.finish(a, people.me(a), piece, new Pieces.Finish(UUID.randomUUID(), step, ctx.today().minusDays(before), null, null), step.equals("STEEL") ? photo("Ferraillage") : null); return null; });
            }
        }
    }

    private static BigDecimal at(double start, double more) { return BigDecimal.valueOf(Math.round((start + more) * 1e6), 6); }

    /** A drawing that says it is one: ground, trench, pipe. */
    static MultipartFile photo(String what) {
        BufferedImage img = new BufferedImage(640, 480, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        g.setColor(new Color(0xBFD9EA)); g.fillRect(0, 0, 640, 170);
        g.setColor(new Color(0xB98B5E)); g.fillRect(0, 170, 640, 310);
        g.setColor(new Color(0x6E4B2E)); g.fillPolygon(new int[] {250, 390, 560, 80}, new int[] {170, 170, 480, 480}, 4);
        g.setColor(what.equals("Ferraillage") ? new Color(0x8A8F94) : new Color(0x1F5F8B)); g.fillPolygon(new int[] {305, 335, 400, 240}, new int[] {190, 190, 480, 480}, 4);
        g.setColor(Color.WHITE); g.fillRect(12, 12, 190, 26); g.setColor(Color.DARK_GRAY); g.drawString("Démo : " + what, 20, 30);
        g.dispose();
        return jpeg(img);
    }

    /** T417: a photo taken in a pocket: nothing can be read on it, so the office refuses it. */
    static MultipartFile darkPhoto() { return jpeg(new BufferedImage(640, 480, BufferedImage.TYPE_INT_RGB)); }

    private static MultipartFile jpeg(BufferedImage img) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            ImageIO.write(img, "jpg", out);
            return new InMemoryMultipartFile("photo", "photo-demo.jpg", "image/jpeg", out.toByteArray());
        } catch (IOException e) {
            throw new IllegalStateException("ImageIO write failed", e);
        }
    }
}
