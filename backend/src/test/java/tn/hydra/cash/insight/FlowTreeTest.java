package tn.hydra.cash.insight;

import org.junit.jupiter.api.Test;
import tn.hydra.cash.insight.FlowTree.Level;
import tn.hydra.cash.insight.FlowTree.Place;
import tn.hydra.cash.insight.FlowTree.View;
import tn.hydra.exception.BadRequestException;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** T28: the shape of the tree, without a database. */
class FlowTreeTest {

    private final UUID site = UUID.randomUUID();

    @Test
    void eachReading_startsWithItsOwnLevel_andEndsWithTheLines() {
        assertThat(FlowTree.place(View.PROJECT, "OUT/REAL").next()).isEqualTo(Level.PROJECT);
        assertThat(FlowTree.place(View.PARTY, "OUT/REAL").next()).isEqualTo(Level.PARTY);
        assertThat(FlowTree.place(View.ACCOUNT, "IN/REAL").next()).isEqualTo(Level.ACCOUNT);
        assertThat(FlowTree.place(View.PERIOD, "OUT/BACK").next()).isEqualTo(Level.MONTH);
        assertThat(FlowTree.place(View.PROJECT, "OUT/REAL/" + site + "/MATERIAUX").next()).isEqualTo(Level.PARTY);
        assertThat(FlowTree.place(View.PROJECT, "OUT/REAL/" + site + "/MATERIAUX/-").next()).isNull();
        assertThat(FlowTree.levels(View.PROJECT, "TRANSFER")).containsExactly(Level.ACCOUNT, Level.INTO);
    }

    @Test
    void aPathThatDoesNotExist_isRefused_beforeAnySql() {
        for (String path : List.of("", "OUT", "OUT/X", "TRANSFER/REAL", "OUT/REAL/1 or 1=1", "OUT/REAL/" + site + "/mat'", "OUT/REAL/-/-/-/-")) {
            assertThatThrownBy(() -> FlowTree.place(View.PROJECT, path)).as(path).isInstanceOf(BadRequestException.class);
        }
        assertThatThrownBy(() -> FlowTree.place(View.PERIOD, "OUT/REAL/2026-13")).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> FlowTree.view("COLOR")).isInstanceOf(BadRequestException.class);
    }

    @Test
    void whatIsNotGiven_isLookedForAsEmpty() {
        FlowFilter.Where w = new FlowFilter.Where();
        Place place = FlowTree.place(View.PROJECT, "OUT/REAL/" + site + "/-");
        FlowTree.narrow(w, place);
        assertThat(w.sql.toString()).contains("is null");
        assertThat(w.args).containsExactly("OUT", "REAL", site);
    }

    @Test
    void everyNode_hasAFrenchName() {
        assertThat(FlowTree.label(Level.MONTH, "2026-08", null)).isEqualTo("Août 2026");
        assertThat(FlowTree.label(Level.NATURE, "MATERIAUX", null)).isEqualTo("Matériaux");
        assertThat(FlowTree.label(Level.NATURE, "CAUTION", null)).isEqualTo("Caution");
        assertThat(FlowTree.label(Level.NATURE, "ECART_CAISSE", null)).isEqualTo("Écart de caisse");
        assertThat(FlowTree.label(Level.PROJECT, null, null)).isEqualTo("Sans chantier");
        assertThat(FlowTree.group("OUT", "BACK")).isEqualTo("Argent qui doit revenir");
    }
}
