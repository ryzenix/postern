package io.github.ryzenix.postern.audit.service;

import io.github.ryzenix.postern.audit.domain.AuditEntry;
import io.github.ryzenix.postern.audit.domain.AuditEvent;
import io.github.ryzenix.postern.audit.domain.AuditPage;
import io.github.ryzenix.postern.audit.domain.AuditQuery;
import io.github.ryzenix.postern.audit.domain.AuditRepository;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The only writer of the audit log, and the only reader. */
@Service
public class AuditService {

    private final AuditRepository audit;

    public AuditService(AuditRepository audit) {
        this.audit = audit;
    }

    /**
     * Stores the event as part of the caller's transaction and returns its id. It refuses to run without one:
     * a row that commits on its own could describe a change that was rolled back.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public long record(AuditEvent event) {
        return audit.insert(event);
    }

    /**
     * One page of rows of one organization, newest first. This method does not check who is asking: the
     * caller must have authorized the request, and the query always stays inside the given organization.
     */
    @Transactional(readOnly = true)
    public AuditPage page(AuditQuery query) {
        List<AuditEntry> rows = audit.find(query);
        boolean hasMore = rows.size() > query.limit();
        return new AuditPage(hasMore ? rows.subList(0, query.limit()) : rows, hasMore);
    }
}