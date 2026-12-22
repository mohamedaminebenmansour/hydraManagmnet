package tn.hydra.process.run;

import org.springframework.stereotype.Service;
import tn.hydra.process.ProcessSubjectHandler;

/**
 * Finds the module that owns the document of a request (F7).
 */
@Service
public class DocumentOwner {

    private final org.springframework.beans.factory.ObjectProvider<ProcessSubjectHandler> subjectHandlers;

    public DocumentOwner(org.springframework.beans.factory.ObjectProvider<ProcessSubjectHandler> subjectHandlers) {
        this.subjectHandlers = subjectHandlers;
    }

    /** F7: the handler of a document type, or null (cash and tickets keep their own hooks above). */
    public ProcessSubjectHandler subjectHandler(String subjectType) {
        if (subjectType == null) return null;
        return subjectHandlers.orderedStream().filter(h -> subjectType.equals(h.subjectType())).findFirst().orElse(null);
    }
}
