package tn.hydra.imports;

import org.springframework.security.core.Authentication;

import java.util.List;
import java.util.UUID;

/** One kind of list that comes from Excel. The first field is the name, and it is required. */
interface ListImport {

    /** record: PARTY, ITEM, CONTRACT, MOVE or POT (V254). */
    record Made(String record, UUID id, String name) {}

    /** The word of its address and of its imports: « parties ». */
    String kind();

    /** Name of the model file, and of the sheet in it. */
    String title();

    /** The rights of the form that creates one record (IX8): all of them. */
    List<String> rights();

    List<ImportField> fields();

    /** What will happen to each line, against HYDRA and against the lines above it. Writes nothing. */
    List<ImportRow> check(Authentication auth, List<ImportRow> rows, String defaultType);

    /** Creates this line with the same service as the form. confirmed: a person said that it is not the similar one. */
    List<Made> create(Authentication auth, ImportRow row, boolean confirmed);

    /** IX11: why this record cannot go any more, in words. Null: nobody used it. */
    String used(Authentication auth, Made made);

    /** IX10: as if this line had never come. Called only when nothing of the whole import is used. */
    void undo(Authentication auth, Made made);
}
