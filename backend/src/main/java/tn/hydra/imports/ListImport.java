package tn.hydra.imports;

import org.springframework.security.core.Authentication;

import java.util.List;

/** One kind of list that comes from Excel. The first field is the name, and it is required. */
interface ListImport {

    /** Name of the model file, and of the sheet in it. */
    String title();

    List<ImportField> fields();

    /** What will happen to each line, against HYDRA and against the lines above it. Writes nothing. */
    List<ImportRow> check(Authentication auth, List<ImportRow> rows, String defaultType);

    /** Creates this line with the same service as the form. confirmed: a person said that it is not the similar one. */
    void create(Authentication auth, ImportRow row, boolean confirmed);
}
