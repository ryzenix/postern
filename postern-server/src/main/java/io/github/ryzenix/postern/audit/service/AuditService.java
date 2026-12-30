package io.github.ryzenix.postern.audit.service;

import io.github.ryzenix.postern.audit.domain.AuditEvent;
import io.github.ryzenix.postern.audit.domain.AuditRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** The only writer of the audit log. */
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
}