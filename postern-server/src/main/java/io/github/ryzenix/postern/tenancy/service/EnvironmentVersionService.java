package io.github.ryzenix.postern.tenancy.service;

import io.github.ryzenix.postern.tenancy.domain.EnvironmentVersionRepository;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * The config version of an environment tells SDKs and caches that something they can see has changed.
 * It must move in the same transaction as the change itself, so these methods refuse to run without one.
 */
@Service
public class EnvironmentVersionService {

    private final EnvironmentVersionRepository versions;

    public EnvironmentVersionService(EnvironmentVersionRepository versions) {
        this.versions = versions;
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void bump(UUID environmentId) {
        versions.bump(environmentId);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void bumpAll(UUID projectId) {
        versions.bumpAll(projectId);
    }
}