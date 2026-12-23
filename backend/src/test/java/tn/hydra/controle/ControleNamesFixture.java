package tn.hydra.controle;

import tools.jackson.databind.json.JsonMapper;

import java.nio.file.Path;
import java.util.List;

/** The invented names file of the tests, read like the private one. */
final class ControleNamesFixture {

    private ControleNamesFixture() {}

    static ControleNames names() {
        return ControleNamesConfig.load(
                Path.of("src/test/resources/controle/noms-exemple.json"), JsonMapper.shared());
    }

    static List<String> sites() {
        return names().sites().stream().map(ControleNames.Site::sheet).toList();
    }

    static List<String> partners() {
        return names().partners().stream().map(ControleNames.Partner::sheet).toList();
    }

    static List<String> subcontractors() {
        return names().subcontractors().stream().map(ControleNames.Subcontractor::sheet).toList();
    }
}
