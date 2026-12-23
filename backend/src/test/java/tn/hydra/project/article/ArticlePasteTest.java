package tn.hydra.project.article;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** T91 (docs/modules/project/articles-a-la-main.md AM2, AM3): the next number, and the lines copied from Excel. */
class ArticlePasteTest {

    @Test
    void theNextNumber_followsTheLastOne() {
        assertThat(ArticleNumbers.next(List.of("2.12", "2.13"))).isEqualTo("2.14");
        assertThat(ArticleNumbers.next(List.of("Prix N°09"))).isEqualTo("Prix N°10");
        assertThat(ArticleNumbers.next(List.of("101a", "101b"))).isEqualTo("101c");
        assertThat(ArticleNumbers.next(List.of("3", "1", "2"))).as("3 is taken").isEqualTo("4");
        assertThat(ArticleNumbers.next(List.of("A1", "bis"))).as("nothing clear").isNull();
        assertThat(ArticleNumbers.next(java.util.Arrays.asList(null, " "))).isNull();
    }

    @Test
    void excelLines_areRead_withTheirProblems() {
        List<ArticlePaste.Row> rows = ArticlePaste.read("N°\tDésignation\tUnité\tQuantité\tPU\n2.1\tTuyau PEHD DN110\tml\t1 250,5\t42,300\r\n\n\tRegard\tu\t4\t\n2.3\tVanne\tu\tdeux\t10\n"
                + "Terrassement\tm3\t1.250,5\t8\nTotal HT\t\t\t\t52 000");
        assertThat(rows).extracting(ArticlePaste.Row::designation).containsExactly("Tuyau PEHD DN110", "Regard", "Vanne", "Terrassement");
        assertThat(rows.get(0).quantity()).isEqualByComparingTo("1250.5");
        assertThat(rows.get(0).unitPrice()).isEqualByComparingTo("42.3");
        assertThat(rows.get(0).problem()).isNull();
        assertThat(rows.get(1).problem()).contains("prix");
        assertThat(rows.get(2).problem()).contains("« deux »");
        assertThat(rows.get(3).articleNo()).as("four columns: no number").isNull();
        assertThat(rows.get(3).quantity()).isEqualByComparingTo(new BigDecimal("1250.5"));
        assertThat(ArticlePaste.read(null)).isEmpty();
    }
}
