package tn.hydra.project;

import org.junit.jupiter.api.Test;
import tn.hydra.support.WebCompany;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/** T207: the folders of a chantier are made at the first visit. Several pages opened at the same moment make them once, and nobody sees an error. */
class FoldersOnceTest extends WebCompany {

    @Test
    void manyFirstVisits_makeTheFoldersOnce() {
        jdbc.update("delete from doc_folder where project_id = ?", site);
        List<Integer> answers = IntStream.range(0, 8).mapToObj(i -> CompletableFuture.supplyAsync(() -> get(gerant, "/api/projects/" + site))).toList()
                .stream().map(CompletableFuture::join).map(HttpResponse::statusCode).toList();
        assertThat(answers).containsOnly(200);
        assertThat(jdbc.queryForObject("select count(*) - count(distinct code) from doc_folder where project_id = ?", Integer.class, site)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from doc_folder where project_id = ?", Integer.class, site)).isPositive();
    }
}
