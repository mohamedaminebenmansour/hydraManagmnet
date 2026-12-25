package tn.hydra.process.run;

import java.util.Optional;
import java.util.UUID;

/** A document that already says what the first step of a request would ask (DP-N). A module answers for its own documents; the engine only writes who said it, and where. */
public interface StepProof {

    /** by: the person who signed the document. words: read in the history of the request. */
    record Said(UUID by, String words) {}

    Optional<Said> said(UUID orgId, String subjectType, UUID subjectId, String stepKey);
}
