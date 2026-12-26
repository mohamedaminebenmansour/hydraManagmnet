package tn.hydra.subcontract;

import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import tn.hydra.support.WebCompany;
import tn.hydra.user.AppUserRepository;

import java.net.http.HttpResponse;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** T179 (docs/modules/subcontract/modele-de-contrat.md CM1 to CM11) through the real server. Invented data only. */
class ContractTextTest extends WebCompany {

    private static final String MODELS = "/api/contract-models";

    @org.springframework.beans.factory.annotation.Autowired private ContractTextService texts;
    @org.springframework.beans.factory.annotation.Autowired private AppUserRepository users;

    private String contract;

    @BeforeEach
    void contract() {
        contract = add("ST-A-1", party("SUB", "ST-1"));
    }

    /** « Done » of ROAD-2 step 33: change a model → the contracts already made do not change. */
    @Test
    void aModelChanges_theContractsMadeBefore_doNot() throws Exception {
        String pose = model("Pose, avec notre matériel");
        ok(facts());
        String made = ok(make(gerant, UUID.randomUUID(), pose, "FR", 0, "Un gardien la nuit.", null));
        assertThat(JsonPath.<List<Object>>read(made, "$.made")).hasSize(1);
        assertThat(text(made, "$.made[0].says")).startsWith("Fait le ").contains("avec « Pose, avec notre matériel », version 1.");
        String t = text(made, "$.made[0].id"), before = row(t);
        assertThat(before).contains("en 40 jours", "ST-1", "« PRJ-A »", "Cent mille dinars", "10 %").doesNotContain("Avec chaque demande de paiement", "{durée}", "à compléter : durée");
        String pdf = pdf(t);

        String body = "Article {n}. Objet\nTout est neuf : {objet}.\n\n{tableau des prix}";
        ok(put(gerant, MODELS + "/" + pose, save("Pose, avec notre matériel", body, 1)));
        assertThat(first(ok(get(gerant, MODELS)), one(pose) + ".now.number")).isEqualTo("2");
        assertThat(row(t)).isEqualTo(before);
        assertThat(pdf(t)).isEqualTo(pdf);
        assertThat(text(page(), "$.changed")).as("the answers did not change").isEqualTo("false");

        // an answer changes: said, and a new text is one press; the old one stays
        ok(put(gerant, "/api/subcontracts/" + contract + "/facts", "{\"facts\":[{\"kind\":\"DAYS\",\"answer\":\"VALUE\",\"number\":60}],\"rev\":\"" + text(ok(get(gerant, "/api/subcontracts/" + contract + "/facts")), "$.rev") + "\"}"));
        assertThat(text(page(), "$.changed")).isEqualTo("true");
        String again = ok(make(gerant, UUID.randomUUID(), pose, "FR", 1, null, null));
        assertThat(JsonPath.<List<Integer>>read(again, "$.made[*].number")).containsExactly(2, 1);
        assertThat(text(again, "$.changed")).isEqualTo("false");
        assertThat(row(t)).isEqualTo(before);
        assertThatThrownBy(() -> jdbc.update("update sub_contract_text set body = 'x' where id = ?::uuid", t)).hasMessageContaining("CONTRACT_TEXT_FROZEN");
        assertThatThrownBy(() -> jdbc.update("update sub_model_version set body = 'xx' where model_id = ?::uuid", pose)).hasMessageContaining("CONTRACT_MODEL_FROZEN");
    }

    /** CM4, CM5: a question without an answer is said and may stay; « rien n'est écrit » takes the paragraph out. */
    @Test
    void holes_areSaid_andTheCompanyMayRefuseThem() {
        String pose = model("Pose, avec notre matériel");
        String p = page();
        assertThat(JsonPath.<List<List<String>>>read(p, "$.choices[?(@.id == '" + pose + "')].holes").getFirst()).contains("durée", "paiement", "retard", "matricule sous-traitant").doesNotContain("montant", "retenue");
        String made = ok(make(gerant, UUID.randomUUID(), pose, "FR", 0, null, null));
        assertThat(row(text(made, "$.made[0].id"))).contains("[à compléter : durée]");
        ok(put(gerant, "/api/controls/SUB_TEXT_HOLES", "{\"mode\":\"BLOCK\",\"fromAmount\":null,\"limit\":null}"));
        String refusal = make(gerant, UUID.randomUUID(), pose, "FR", 1, null, null).body();
        assertThat(refusal).contains("ne sont pas écrites dans le contrat", "durée");
    }

    /** CM6: « Projet » stays until the contract is signed AND its scan is there; then the text is closed. */
    @Test
    void projet_staysUntilTheSignedScan_onEveryPage() throws Exception {
        for (int i = 0; i < 60; i++) jdbc.update("insert into sub_contract_line (org_id, contract_id, position, designation, unit, quantity, unit_price, created_by) values (?, ?::uuid, ?, ?, 'ML', 1, 1, ?)", org, contract, i + 2, "Ligne " + i, gerantId);
        String pose = model("Fourniture et pose"), t = text(ok(make(gerant, UUID.randomUUID(), pose, "BOTH", 0, null, null)), "$.made[0].id");
        List<String> pages = pages(t);
        assertThat(pages).hasSizeGreaterThan(3).allSatisfy(x -> assertThat(x).contains(ContractPdf.DRAFT, ContractPdf.STARTING, "Page "));
        assertThat(pages.getFirst()).contains("En cas de différence, le texte français compte.");
        ok(post(gerant, "/api/subcontracts/" + contract + "/proofs/sign", "{\"signedOn\":\"" + today + "\"}"));
        assertThat(pages(t)).as("signed, but nobody can see the paper").allSatisfy(x -> assertThat(x).contains(ContractPdf.DRAFT));
        refused(make(gerant, UUID.randomUUID(), pose, "FR", 1, null, null), 409, "CONTRACT_TEXT_SIGNED");
        ok(form(gerant, "/api/subcontracts/" + contract + "/proofs/file?paper=CONTRACT", "nothing", null, "file", "image/png", 1));
        assertThat(pages(t)).allSatisfy(x -> assertThat(x).contains(ContractPdf.COPY).doesNotContain(ContractPdf.DRAFT, "PROJET"));
        assertThat(text(page(), "$.draft")).isEqualTo("false");
    }

    /** CM7: the warning of a starting text leaves with the lawyer, for this version only. */
    @Test
    void theLawyerReadsAVersion_notTheNext() throws Exception {
        String pose = model("Fourniture et pose");
        assertThat(first(ok(get(gerant, MODELS)), one(pose) + ".starting")).isEqualTo("true");
        refused(post(gerant, MODELS + "/" + pose + "/read-by-lawyer", "{\"on\":\"" + today.plusDays(1) + "\",\"number\":1}"), 400, "CONTRACT_MODEL_LAWYER");
        ok(post(gerant, MODELS + "/" + pose + "/read-by-lawyer", "{\"on\":\"" + today + "\",\"number\":1}"));
        refused(post(gerant, MODELS + "/" + pose + "/read-by-lawyer", "{\"on\":\"" + today + "\",\"number\":1}"), 409, "CONTRACT_MODEL_OLD");
        String t = text(ok(make(gerant, UUID.randomUUID(), pose, "FR", 0, null, null)), "$.made[0].id");
        assertThat(pages(t)).allSatisfy(x -> assertThat(x).doesNotContain("avocat"));
        ok(put(gerant, MODELS + "/" + pose, save("Fourniture et pose", "Un autre texte {contrat}", 1)));
        assertThat(first(ok(get(gerant, MODELS)), one(pose) + ".starting")).isEqualTo("true");
    }

    @Test
    void models_mistakes_andTheCompanysOwn() {
        String pose = model("Pose, avec notre matériel");
        refused(put(gerant, MODELS + "/" + pose, save("Pose", "Le {prix du jour}", 1)), 400, "CONTRACT_MODEL_PLACE");
        refused(post(gerant, MODELS, save("Pose, avec notre matériel", "Un texte", null)), 409, "CONTRACT_MODEL_EXISTS");
        refused(post(gerant, MODELS, save("Vide", " ", null)), 400, "CONTRACT_MODEL_EMPTY");
        ok(put(gerant, MODELS + "/" + pose, save("Pose de tuyaux", "Une retenue de 10 %, {montant}", 1)));
        refused(put(gerant, MODELS + "/" + pose, save("Pose de tuyaux", "Une autre personne écrit", 1)), 409, "CONTRACT_MODEL_OLD");
        String all = ok(get(gerant, MODELS));
        assertThat(JsonPath.<List<List<String>>>read(all, "$.models[?(@.id == '" + pose + "')].figures").getFirst()).containsExactly("10 %");
        ok(post(gerant, MODELS + "/" + pose + "/active", "{\"active\":false}"));
        assertThat(page()).doesNotContain("Pose de tuyaux");
        refused(make(gerant, UUID.randomUUID(), pose, "FR", 0, null, null), 404, "CONTRACT_MODEL_NOT_FOUND");
        String mine = ok(post(gerant, MODELS, save("Le nôtre", "Contrat {contrat}\n\n{tableau des prix}", null))), id = JsonPath.<List<String>>read(mine, "$.models[?(@.label == 'Le nôtre')].id").getFirst();
        assertThat(first(mine, one(id) + ".starting")).as("written by the company").isEqualTo("false");
        refused(make(gerant, UUID.randomUUID(), id, "AR", 0, null, null), 409, "CONTRACT_NO_ARABIC");
        refused(put(gerant, MODELS + "/settings", "{\"lang\":\"EN\",\"counts\":\"FR\"}"), 400, "CONTRACT_LANG");
        ok(put(gerant, MODELS + "/settings", "{\"lang\":\"BOTH\",\"counts\":\"AR\"}"));
        assertThat(text(page(), "$.setting.counts")).isEqualTo("AR");
    }

    @Test
    void rights_otherCompany_otherSite_twice_andTwoPeople() {
        String pose = model("Pose, avec notre matériel"), chef = member("CHEF_PROJET", site), away = member("CHEF_PROJET", otherSite), store = member("MAGASINIER", site);
        UUID id = UUID.randomUUID();
        ok(make(chef, id, pose, "FR", 0, null, null));
        ok(make(chef, id, pose, "FR", 0, null, null));                                                                  // the same press twice
        assertThat(JsonPath.<List<Object>>read(page(), "$.made")).hasSize(1);
        assertThat(get(away, url("")).statusCode()).isIn(403, 404);
        assertThat(make(away, UUID.randomUUID(), pose, "FR", 1, null, null).statusCode()).isIn(403, 404);
        assertThat(get(away, url("/" + id + "/pdf")).statusCode()).isIn(403, 404);
        assertThat(get(store, url("")).statusCode()).isEqualTo(403);
        String other = stranger();
        assertThat(get(other, url("")).statusCode()).isEqualTo(404);
        assertThat(put(other, MODELS + "/" + pose, save("Volé", "Un texte", 1)).statusCode()).isEqualTo(404);
        assertThat(ok(get(other, MODELS))).doesNotContain(pose);
        // two people make a text at the same moment, on what both of them read: one is told
        List<Integer> codes = java.util.stream.Stream.of(gerant, chef).map(who -> CompletableFuture.supplyAsync(() -> make(who, UUID.randomUUID(), pose, "FR", 1, null, null).statusCode())).toList()
                .stream().map(CompletableFuture::join).sorted().toList();
        assertThat(codes).containsExactly(200, 409);
    }

    private String url(String more) { return "/api/subcontracts/" + contract + "/text" + more; }
    private String page() { return ok(get(gerant, url(""))); }
    private static String first(String json, String path) { return JsonPath.<List<Object>>read(json, path).getFirst().toString(); }
    private static String one(String id) { return "$.models[?(@.id == '" + id + "')]"; }
    private String model(String label) { return JsonPath.<List<String>>read(ok(get(gerant, MODELS)), "$.models[?(@.label == '" + label + "')].id").getFirst(); }

    private HttpResponse<String> make(String who, UUID id, String model, String lang, int last, String extra, String reason) {
        return post(who, url(""), "{\"id\":\"" + id + "\",\"modelId\":\"" + model + "\",\"lang\":\"" + lang + "\",\"counts\":\"FR\",\"last\":" + last + ",\"extra\":" + (extra == null ? "null" : "\"" + extra + "\"")
                + ",\"reason\":" + (reason == null ? "null" : "\"" + reason + "\"") + "}");
    }

    private static String save(String label, String body, Integer number) {
        return "{\"label\":\"" + label + "\",\"title\":\"Contrat {contrat}\",\"body\":\"" + body.replace("\n", "\\n") + "\",\"titleAr\":null,\"bodyAr\":null,\"number\":" + number + "}";
    }

    private String row(String t) { return jdbc.queryForObject("select title || body || coalesce(extra, '') || prices::text from sub_contract_text where id = ?::uuid", String.class, t); }
    private String pdf(String t) throws Exception { return String.join("\n", pages(t)); }

    private List<String> pages(String t) throws Exception {
        byte[] file = texts.pdf(users.findById(gerantId).orElseThrow(), UUID.fromString(contract), UUID.fromString(t));
        PdfReader r = new PdfReader(file);
        List<String> out = new java.util.ArrayList<>();
        for (int i = 1; i <= r.getNumberOfPages(); i++) out.add(new PdfTextExtractor(r).getTextFromPage(i).replaceAll("\\s+", " "));
        return out;
    }

    private HttpResponse<String> facts() {
        String yes = "{\"kind\":\"%s\",\"answer\":\"VALUE\",%s}", no = "{\"kind\":\"%s\",\"answer\":\"NOTHING\"}";
        return put(gerant, "/api/subcontracts/" + contract + "/facts", "{\"facts\":[" + String.join(",", yes.formatted("DAYS", "\"number\":40"), no.formatted("PAPERS"), yes.formatted("PAY", "\"choice\":[\"ATTACHMENT\"],\"number\":30"))
                + "],\"rev\":null}");
    }

    private String add(String reference, UUID who) {
        return text(ok(post(gerant, "/api/subcontracts", "{\"reference\":\"" + reference + "\",\"title\":\"Pose\",\"projectId\":\"" + site + "\",\"partyId\":\"" + who
                + "\",\"priceBasis\":\"TTC\",\"vatRate\":19,\"retentionRate\":10,\"advanceCapRate\":10,\"supplyRule\":\"ASK\",\"note\":null,"
                + "\"lines\":[{\"designation\":\"Pose\",\"unit\":\"ML\",\"quantity\":1000,\"unitPrice\":100}]}")), "$.id");
    }
}
