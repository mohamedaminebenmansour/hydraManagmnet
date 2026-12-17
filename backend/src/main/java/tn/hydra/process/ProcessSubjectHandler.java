package tn.hydra.process;

import java.util.UUID;

/**
 * F7 (doc 36 P10, D135): one visa mechanism for every document type. A module that sends its documents through
 * the {@code process_*} engine implements this interface; the engine calls it when the visa ends.
 * Both methods run inside the transaction of the last visa / the refusal.
 */
public interface ProcessSubjectHandler {

    /** {@code process_instance.subject_type} handled, e.g. {@code PURCHASE_ORDER}. */
    String subjectType();

    /** Every step is done: the document becomes valid (e.g. BC → CONFIRMED). */
    void onApproved(UUID subjectId, UUID orgId, UUID approvedBy);

    /** A step was refused; {@code reason} is the refusal comment (required by the engine). */
    void onRejected(UUID subjectId, UUID orgId, UUID rejectedBy, String reason);
}
