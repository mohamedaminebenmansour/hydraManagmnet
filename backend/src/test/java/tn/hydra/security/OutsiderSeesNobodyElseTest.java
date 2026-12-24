package tn.hydra.security;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import tn.hydra.support.ServerTest;

import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * DP-23 (docs/core/DESIGN-PLAN.md): a subcontractor never sees another one. Somebody with the ready-made role « Sous-traitant » opens every address
 * this role may read on a chantier where another company works: nothing may name that company, its people, its quantity or its hours. Fake data only.
 */
class OutsiderSeesNobodyElseTest extends ServerTest {

    private static final String OTHER = "ST-VOISIN", PERSON = "PERSONNE-VOISINE", TRADE = "Poseur voisin", QUANTITY = "137";

    @Autowired @Qualifier("requestMappingHandlerMapping") private RequestMappingHandlerMapping routes;

    private final LocalDate today = LocalDate.now(ZoneId.of("Africa/Tunis"));
    private UUID gerant, site, article, version;
    private String outsider;

    @BeforeEach
    void anotherCompanyWorksHere() {
        gerant = company("SOC-A");
        site = project("PRJ-A", gerant);
        article = id("insert into project_article (org_id, project_id) values (?, ?) returning id", org, site);
        version = id("insert into bordereau_version (org_id, project_id, version_no, label, status) values (?, ?, 1, 'V1', 'ACTIVE') returning id", org, site);
        jdbc.update("""
                insert into bordereau_line (org_id, version_id, section_path, article_no, sort_order, designation, unit_raw, unit, quantity, unit_price, article_id)
                values (?, ?, array['Lot 1'], '101', 1, 'Pose PEHD', 'ML', 'ML', 400, 20, ?)
                """, org, version, article);
        UUID party = id("insert into party (org_id, type, name) values (?, 'SUB', ?) returning id", org, OTHER);
        UUID contract = id("insert into sub_contract (org_id, reference, title, project_id, party_id, created_by) values (?, 'CT-VOISIN', 'Pose', ?, ?, ?) returning id", org, site, party, gerant);
        id("insert into sub_contract_line (org_id, contract_id, position, designation, unit, quantity, unit_price, created_by, article_id) values (?, ?, 1, 'Pose PEHD', 'ml', 300, 12, ?, ?) returning id",
                org, contract, gerant, article);
        // The other company's person is a member of the same chantier.
        UUID neighbour = user("SOUS_TRAITANT", false);
        jdbc.update("update app_user set full_name = ? where id = ?", PERSON, neighbour);
        jdbc.update("insert into project_member (project_id, user_id) values (?, ?)", site, neighbour);
        // Their work and their hours, as the site writes them and the office accepts them.
        String chef = member("CHEF_CHANTIER", site), owner = signIn(gerant);
        UUID work = UUID.randomUUID();
        ok(form(chef, "/api/site-days", "sheet", "{\"id\":\"" + UUID.randomUUID() + "\",\"projectId\":\"" + site + "\",\"day\":\"" + today + "\",\"version\":null,\"lines\":[{\"kind\":\"PEOPLE\",\"name\":\""
                + TRADE + "\",\"quantity\":4,\"hours\":8,\"articleId\":\"" + article + "\",\"contractId\":\"" + contract + "\"}],\"works\":[{\"id\":\"" + work + "\",\"articleId\":\"" + article
                + "\",\"quantity\":" + QUANTITY + "}]}", "files", "image/png", 0));
        ok(post(owner, "/api/field-entries/" + work + "/accept", "{\"work\":{\"articleKey\":\"" + article + "\",\"quantity\":" + QUANTITY + ",\"contractId\":\"" + contract + "\"}}"));
        outsider = member("SOUS_TRAITANT", site);
    }

    private String articlePage() { return "/api/projects/" + site + "/articles/" + article; }

    @Test
    void theData_isReallyThere_forTheOffice() {
        String all = ok(get(signIn(gerant), articlePage()));
        assertThat(all).contains(OTHER, TRADE, QUANTITY);
        assertThat(ok(get(member("CONDUCTEUR", site), articlePage()))).contains(OTHER, TRADE);
        assertThat(ok(get(member("CHEF_CHANTIER", site), articlePage()))).contains(OTHER, TRADE);
        assertThat(ok(get(member("CHEF_PROJET", site), "/api/projects/" + site + "/members"))).contains(PERSON);
    }

    @Test
    void theArticle_staysOpen_withoutTheWorkOfTheOthers() {
        String page = ok(get(outsider, articlePage()));
        assertThat(JsonPath.<Number>read(page, "$.head.quantity").doubleValue()).isEqualTo(400);
        assertThat(JsonPath.<Object>read(page, "$.laid")).isNull();
        assertThat(JsonPath.<Object>read(page, "$.time")).isNull();
    }

    /** Every address with GET, read from the server itself: a page added tomorrow is tried too. */
    @Test
    void noAddress_namesTheOtherCompany() {
        List<String> said = new ArrayList<>(), opened = new ArrayList<>();
        routes.getHandlerMethods().forEach((info, method) -> {
            if (!info.getMethodsCondition().getMethods().contains(RequestMethod.GET)) return;
            for (String pattern : info.getPatternValues()) {
                String path = filled(pattern);
                if (path == null) continue;
                HttpResponse<String> r = get(outsider, path);
                if (r.statusCode() != 200) continue;
                opened.add(pattern);
                for (String secret : List.of(OTHER, PERSON, TRADE, "CT-VOISIN")) if (r.body().contains(secret)) said.add(pattern + " : " + secret + right(method));
            }
        });
        assertThat(opened).as("addresses really opened").contains("/api/projects/{projectId}/articles/{articleId}", "/api/sites", "/api/home").hasSizeGreaterThan(15);
        assertThat(said).isEmpty();
    }

    /** The address with this chantier in it; null when it asks for something else (one ticket, one invoice…), whose page has its own right. */
    private String filled(String pattern) {
        if (!pattern.startsWith("/api/")) return null;
        String path = pattern;
        for (Map.Entry<String, UUID> e : Map.of("{projectId}", site, "{articleId}", article, "{versionId}", version).entrySet()) path = path.replace(e.getKey(), e.getValue().toString());
        if (path.matches("/api/(projects|cash/insight/dashboard/projects)/\\{id}.*")) path = path.replace("{id}", site.toString());
        return path.contains("{") ? null : path + "?projectId=" + site + "&project=" + site;
    }

    private static String right(HandlerMethod m) {
        PreAuthorize p = m.getMethodAnnotation(PreAuthorize.class);
        return p == null ? "" : " (" + p.value() + ")";
    }
}
