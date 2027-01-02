package io.github.ryzenix.postern.tenancy.service;

import io.github.ryzenix.postern.tenancy.domain.ProjectLockRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Keeps "every flag has a config in every environment" true while flags and environments change at the
 * same time. A lock lasts until the end of the transaction, so these methods refuse to run without one.
 */
@Service
public class ProjectLockService {

    private final ProjectLockRepository locks;

    public ProjectLockService(ProjectLockRepository locks) {
        this.locks = locks;
    }

    /** Taken by everything that creates a flag: flags may be created together, but not during an environment change. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockForFlagCreation(UUID projectId) {
        locks.lockShared(projectId);
    }

    /** Taken by everything that adds or removes an environment: it waits for running flag creations. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void lockForEnvironmentChange(UUID projectId) {
        locks.lockExclusive(projectId);
    }
}