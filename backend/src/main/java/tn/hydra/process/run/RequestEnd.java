package tn.hydra.process.run;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import tn.hydra.audit.EventLogService;
import tn.hydra.cash.CashService;
import tn.hydra.process.ProcessSubjectHandler;

import java.util.UUID;

/** The request is accepted to its end: the document becomes valid. The same for the last visa and for a request nobody had to see (T163). */
@Service
public class RequestEnd {

    private final JdbcTemplate jdbc;
    private final EventLogService audit;
    private final CashService cash;
    private final DocumentOwner documents;

    public RequestEnd(JdbcTemplate jdbc, EventLogService audit, CashService cash, DocumentOwner documents) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.cash = cash;
        this.documents = documents;
    }

    void accepted(UUID instanceId, String subjectType, UUID subjectId, UUID orgId, UUID by) {
        jdbc.update("update process_instance set status = 'COMPLETED', updated_at = now() where id = ?", instanceId);
        audit.log("PROCESS_COMPLETED", "process_instance", instanceId, "{\"completedBy\":\"" + by + "\"}");
        if (subjectId == null) return;
        if ("CASH_MOVEMENT".equals(subjectType)) cash.onProcessCompletedPostMovement(subjectId, by);
        if ("TICKET".equals(subjectType) && orgId != null) {
            jdbc.update("update ticket set status = 'APPROVED', updated_at = now() where id = ? and org_id = ?", subjectId, orgId);
            audit.log("TICKET_APPROVED_BY_PROCESS", "ticket", subjectId, "{\"instanceId\":\"" + instanceId + "\",\"approvedBy\":\"" + by + "\"}");
        }
        // F7: other documents (BC…): their module decides what « approved » means.
        ProcessSubjectHandler handler = documents.subjectHandler(subjectType);
        if (handler != null && orgId != null) handler.onApproved(subjectId, orgId, by);
    }
}
